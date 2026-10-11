package dev.gtnh.factoryautomation.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.IIcon;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import dev.gtnh.factoryautomation.blueprint.BlueprintGeometry;
import dev.gtnh.factoryautomation.blueprint.BlueprintTool;
import dev.gtnh.factoryautomation.gui.GuiBlueprint;
import dev.gtnh.factoryautomation.network.BlueprintNetwork;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** No renderer or GT prototype lookup during startup. Geometry is cached only after holding a blueprint in a world. */
@SideOnly(Side.CLIENT)
public final class BlueprintClient {

    private static final int[] KEYS = { Keyboard.KEY_NUMPAD8, Keyboard.KEY_NUMPAD2, Keyboard.KEY_NUMPAD4,
        Keyboard.KEY_NUMPAD6, Keyboard.KEY_ADD, Keyboard.KEY_SUBTRACT, Keyboard.KEY_NUMPAD5, Keyboard.KEY_NUMPAD9,
        Keyboard.KEY_NUMPAD7 };
    private static final int[][] CORNERS = { { 0, 0, 0 }, { 1, 0, 0 }, { 1, 0, 1 }, { 0, 0, 1 }, { 0, 1, 0 },
        { 1, 1, 0 }, { 1, 1, 1 }, { 0, 1, 1 } };
    private static final int[][] FACES = { { 0, 1, 2, 3 }, { 4, 5, 6, 7 }, { 0, 1, 5, 4 }, { 3, 2, 6, 7 },
        { 0, 3, 7, 4 }, { 1, 2, 6, 5 } };
    private static final int[][] EDGES = { { 0, 1 }, { 1, 2 }, { 2, 3 }, { 3, 0 }, { 4, 5 }, { 5, 6 }, { 6, 7 },
        { 7, 4 }, { 0, 4 }, { 1, 5 }, { 2, 6 }, { 3, 7 } };
    private final KeyBinding[] bindings = new KeyBinding[KEYS.length];
    private final int[] heldTicks = new int[KEYS.length];
    private final Minecraft mc = Minecraft.getMinecraft();
    private final List<Glyph> glyphs = new ArrayList<>();
    private BlueprintData data;
    private byte[] encoded = new byte[0];
    private int cachedRotation = -1;
    private BlockPos inspected;
    private NBTTagCompound summary = new NBTTagCompound();
    private int ticks;
    private int inspectedTick = -1;
    private boolean renderFailed;

    public BlueprintClient() {
        for (int i = 0; i < bindings.length; i++) {
            bindings[i] = new KeyBinding(
                "factoryautomation.blueprint.key_" + i,
                KEYS[i],
                "factoryautomation.blueprint.key_category");
            ClientRegistry.registerKeyBinding(bindings[i]);
        }
    }

    public void receive(NBTTagCompound snapshot) {
        if (data != null && snapshot.getString("blueprint")
            .equals(data.id)) summary = snapshot;
    }

    private boolean held() {
        return mc.theWorld != null && mc.thePlayer != null && BlueprintTool.isTool(mc.thePlayer.getHeldItem());
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!held()) {
            data = null;
            encoded = new byte[0];
            glyphs.clear();
            summary = new NBTTagCompound();
            cachedRotation = -1;
            renderFailed = false;
            return;
        }
        ticks++;
        ItemStack held = mc.thePlayer.getHeldItem();
        byte[] next = BlueprintTool.tag(held)
            .getByteArray("data");
        if (!Arrays.equals(encoded, next)) {
            encoded = Arrays.copyOf(next, next.length);
            data = null;
            glyphs.clear();
            summary = new NBTTagCompound();
            cachedRotation = -1;
            try {
                data = next.length == 0 ? null : BlueprintData.decode(next);
            } catch (RuntimeException exception) {
                FactoryAutomation.LOG.warn("Could not read held machine blueprint", exception);
            }
        }
        if (mc.currentScreen != null || data == null) return;
        for (int i = 0; i < bindings.length; i++) {
            boolean pressed = bindings[i].isPressed();
            heldTicks[i] = bindings[i].getIsKeyPressed() ? heldTicks[i] + 1 : 0;
            if (pressed || heldTicks[i] > 8 && heldTicks[i] % 4 == 0)
                BlueprintNetwork.request(i, mc.thePlayer.inventory.currentItem);
        }
        if (ticks % 10 == 0) BlueprintNetwork.request(-1, mc.thePlayer.inventory.currentItem);
    }

    private BlockPos anchor() {
        if (mc.currentScreen instanceof GuiBlueprint gui && gui.projectionAnchor() != null)
            return gui.projectionAnchor();
        return BlueprintTool.anchor(mc.thePlayer, mc.thePlayer.getHeldItem());
    }

    private void rebuild(int rotation) {
        glyphs.clear();
        for (BlueprintData.Cell cell : data.cells)
            glyphs.add(new Glyph(cell, rotation, data.rotatedPosition(cell.relative, rotation)));
        cachedRotation = rotation;
        inspected = null;
    }

    private void inspect(BlockPos origin) {
        for (Glyph glyph : glyphs) {
            BlockPos p = data.place(glyph.cell.relative, origin, cachedRotation);
            if (!mc.theWorld.blockExists(p.x, p.y, p.z)) glyph.color = 0xFFAA44;
            else {
                Block block = mc.theWorld.getBlock(p.x, p.y, p.z);
                boolean same = Block.blockRegistry.getNameForObject(block)
                    .equals(glyph.cell.block) && mc.theWorld.getBlockMetadata(p.x, p.y, p.z) == glyph.cell.meta;
                if (same && glyph.cell.settings.hasKey("machine"))
                    same = mc.theWorld.getTileEntity(p.x, p.y, p.z) instanceof BaseMetaTileEntity base
                        && base.getMetaTileID() == glyph.cell.settings.getInteger("machine");
                glyph.color = same ? 0x65D8BE : mc.theWorld.isAirBlock(p.x, p.y, p.z) ? 0x88D8FF : 0xFF7777;
                glyph.hidden = glyph.cell.air() && mc.theWorld.isAirBlock(p.x, p.y, p.z);
            }
        }
        inspected = origin;
        inspectedTick = ticks;
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        if (!held() || renderFailed) return;
        Entity camera = mc.renderViewEntity;
        if (camera == null) return;
        double x = camera.lastTickPosX + (camera.posX - camera.lastTickPosX) * event.partialTicks;
        double y = camera.lastTickPosY + (camera.posY - camera.lastTickPosY) * event.partialTicks;
        double z = camera.lastTickPosZ + (camera.posZ - camera.lastTickPosZ) * event.partialTicks;
        try (PreviewRenderState state = new PreviewRenderState()) {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glTranslatef((float) -x, (float) -y, (float) -z);
            if (data == null) {
                BlockPos first = BlueprintTool.start(mc.thePlayer.getHeldItem(), mc.thePlayer.dimension);
                if (first == null || !BlueprintTool.regionMode(mc.thePlayer.getHeldItem())) return;
                MovingObjectPosition hit = mc.objectMouseOver;
                BlockPos last = hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                    ? new BlockPos(hit.blockX, hit.blockY, hit.blockZ)
                    : first;
                state.disableTextures();
                boolean valid = regionValid(first, last);
                int color = valid ? 0x88D8FF : 0xFF7777;
                box(
                    Math.min(first.x, last.x),
                    Math.min(first.y, last.y),
                    Math.min(first.z, last.z),
                    Math.max(first.x, last.x) + 1,
                    Math.max(first.y, last.y) + 1,
                    Math.max(first.z, last.z) + 1,
                    color,
                    35,
                    true);
                box(
                    Math.min(first.x, last.x),
                    Math.min(first.y, last.y),
                    Math.min(first.z, last.z),
                    Math.max(first.x, last.x) + 1,
                    Math.max(first.y, last.y) + 1,
                    Math.max(first.z, last.z) + 1,
                    color,
                    230,
                    false);
                return;
            }
            int rotation = BlueprintTool.projectionRotation(mc.thePlayer, mc.thePlayer.getHeldItem(), data);
            if (mc.currentScreen instanceof GuiBlueprint gui) rotation = gui.projectionRotation(rotation);
            if (rotation != cachedRotation) rebuild(rotation);
            BlockPos origin = anchor();
            if (!origin.equals(inspected) || ticks - inspectedTick >= 10) inspect(origin);
            mc.getTextureManager()
                .bindTexture(TextureMap.locationBlocksTexture);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            try {
                t.setBrightness(15728880);
                for (Glyph glyph : glyphs) {
                    if (glyph.hidden || glyph.cell.air()) continue;
                    BlockPos p = new BlockPos(
                        origin.x + glyph.relative.x,
                        origin.y + glyph.relative.y,
                        origin.z + glyph.relative.z);
                    t.setColorRGBA_I(glyph.color, 110);
                    texturedCube(t, p, glyph.icons);
                }
            } finally {
                t.draw();
            }
            state.disableTextures();
            GL11.glLineWidth(1.25F);
            t.startDrawing(GL11.GL_LINES);
            try {
                for (Glyph glyph : glyphs) {
                    if (glyph.hidden) continue;
                    BlockPos p = new BlockPos(
                        origin.x + glyph.relative.x,
                        origin.y + glyph.relative.y,
                        origin.z + glyph.relative.z);
                    vertices(
                        t,
                        p.x + 0.002,
                        p.y + 0.002,
                        p.z + 0.002,
                        p.x + 0.998,
                        p.y + 0.998,
                        p.z + 0.998,
                        glyph.color,
                        205,
                        false);
                }
            } finally {
                t.draw();
            }
        } catch (RuntimeException exception) {
            renderFailed = true;
            FactoryAutomation.LOG.error("Machine blueprint projection failed", exception);
        }
    }

    private static boolean regionValid(BlockPos first, BlockPos last) {
        long x = Math.abs((long) first.x - last.x) + 1;
        long y = Math.abs((long) first.y - last.y) + 1;
        long z = Math.abs((long) first.z - last.z) + 1;
        return x <= BlueprintGeometry.MAX_EDGE && y <= BlueprintGeometry.MAX_EDGE
            && z <= BlueprintGeometry.MAX_EDGE
            && x * y * z <= BlueprintGeometry.MAX_CELLS;
    }

    @SubscribeEvent
    public void hud(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || !held() || mc.gameSettings.hideGUI) return;
        String first;
        String second;
        int color = 0x65D8BE;
        if (data == null) {
            BlockPos start = BlueprintTool.start(mc.thePlayer.getHeldItem(), mc.thePlayer.dimension);
            first = tr(BlueprintTool.regionMode(mc.thePlayer.getHeldItem()) ? "mode_region" : "mode_machine");
            second = start == null ? tr("capture_hint") : tr("select_end") + " " + start;
        } else {
            first = StatCollector.translateToLocal(data.name) + " · " + data.cells.size();
            int[] p = summary.getIntArray("origin");
            boolean current = p.length == 3 && anchor().equals(new BlockPos(p[0], p[1], p[2]))
                && summary.getString("blueprint")
                    .equals(data.id)
                && summary.getInteger("rotation") == cachedRotation;
            if (!current) second = tr("checking");
            else if (!summary.getString("status")
                .isEmpty()) {
                    second = StatCollector.translateToLocal(summary.getString("status"));
                    color = 0xFFCB8A;
                } else {
                    second = StatCollector.translateToLocalFormatted(
                        "factoryautomation.blueprint.counts",
                        summary.getInteger("kept"),
                        summary.getInteger("removed"),
                        summary.getInteger("replaced"),
                        summary.getInteger("added"));
                    second += " · " + (summary.getInteger("missing") > 0 ? StatCollector.translateToLocalFormatted(
                        "factoryautomation.blueprint.missing_count",
                        summary.getInteger("missing")) : tr("sufficient"));
                    if (summary.getInteger("missing") > 0) color = 0xFF8888;
                }
        }
        int width = Math.min(360, event.resolution.getScaledWidth() - 24);
        int left = (event.resolution.getScaledWidth() - width) / 2;
        int top = event.resolution.getScaledHeight() / 2 + 36;
        try (PreviewRenderState state = new PreviewRenderState()) {
            Gui.drawRect(left - 5, top - 5, left + width + 5, top + 32, 0xB0101B24);
            mc.fontRenderer.drawStringWithShadow(mc.fontRenderer.trimStringToWidth(first, width), left, top, 0x65D8BE);
            mc.fontRenderer
                .drawStringWithShadow(mc.fontRenderer.trimStringToWidth(second, width), left, top + 11, color);
            mc.fontRenderer.drawStringWithShadow(
                mc.fontRenderer.trimStringToWidth(tr(data == null ? "clear_hint" : "keys"), width),
                left,
                top + 22,
                0xBCD7E6);
        }
    }

    private static String tr(String key) {
        return StatCollector.translateToLocal("factoryautomation.blueprint." + key);
    }

    private static void texturedCube(Tessellator t, BlockPos p, IIcon[] icons) {
        for (int i = 0; i < 6; i++) {
            IIcon icon = icons[i];
            if (icon == null) continue;
            for (int j = 0; j < 4; j++) {
                int[] corner = CORNERS[FACES[i][j]];
                t.addVertexWithUV(
                    p.x + corner[0],
                    p.y + corner[1],
                    p.z + corner[2],
                    j == 0 || j == 3 ? icon.getMinU() : icon.getMaxU(),
                    j < 2 ? icon.getMinV() : icon.getMaxV());
            }
        }
    }

    private static void box(double x, double y, double z, double a, double b, double c, int color, int alpha,
        boolean fill) {
        Tessellator t = Tessellator.instance;
        t.startDrawing(fill ? GL11.GL_QUADS : GL11.GL_LINES);
        try {
            vertices(t, x, y, z, a, b, c, color, alpha, fill);
        } finally {
            t.draw();
        }
    }

    private static void vertices(Tessellator t, double x, double y, double z, double a, double b, double c, int color,
        int alpha, boolean fill) {
        t.setColorRGBA_I(color, alpha);
        for (int[] sequence : fill ? FACES : EDGES) for (int index : sequence) {
            int[] corner = CORNERS[index];
            t.addVertex(corner[0] == 0 ? x : a, corner[1] == 0 ? y : b, corner[2] == 0 ? z : c);
        }
    }

    private static final class Glyph {

        final BlueprintData.Cell cell;
        final BlockPos relative;
        final IIcon[] icons = new IIcon[6];
        int color = 0x88D8FF;
        boolean hidden;

        Glyph(BlueprintData.Cell source, int rotation, BlockPos relative) {
            cell = dev.gtnh.factoryautomation.blueprint.BlueprintState.rotated(source, rotation);
            this.relative = relative;
            if (cell.air()) return;
            Block block = (Block) Block.blockRegistry.getObject(cell.block);
            if (block != null) for (int i = 0; i < 6; i++) icons[i] = block.getIcon(i, cell.meta);
        }
    }
}
