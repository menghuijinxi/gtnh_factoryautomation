package dev.gtnh.factoryautomation.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.culling.Frustrum;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.StatCollector;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.structurelib.ConfigurationHandler;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import dev.gtnh.factoryautomation.blueprint.BlueprintGeometry;
import dev.gtnh.factoryautomation.blueprint.BlueprintSummary;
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
    // Native side order: DOWN, UP, NORTH, SOUTH, WEST, EAST. Winding faces outward.
    private static final int[][] FACES = { { 0, 1, 2, 3 }, { 4, 7, 6, 5 }, { 0, 4, 5, 1 }, { 3, 2, 6, 7 },
        { 0, 3, 7, 4 }, { 1, 5, 6, 2 } };
    private static final int[][] EDGES = { { 0, 1 }, { 1, 2 }, { 2, 3 }, { 3, 0 }, { 4, 5 }, { 5, 6 }, { 6, 7 },
        { 7, 4 }, { 0, 4 }, { 1, 5 }, { 2, 6 }, { 3, 7 } };
    private final KeyBinding[] bindings = new KeyBinding[KEYS.length];
    private final int[] heldTicks = new int[KEYS.length];
    private final Minecraft mc = Minecraft.getMinecraft();
    private final List<Glyph> glyphs = new ArrayList<>();
    private final Map<String, List<BlueprintGhostTextures.Layer>[]> textures = new HashMap<>();
    private final List<Glyph> visible = new ArrayList<>();
    private BlueprintData data;
    private byte[] encoded = new byte[0];
    private int cachedRotation = -1;
    private BlockPos inspected;
    private NBTTagCompound summary = new NBTTagCompound();
    private int ticks;
    private int inspectedTick = -1;
    private boolean renderFailed;
    private boolean undoDown;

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
    public void mouse(MouseEvent event) {
        if (event.button != 1 || !event.buttonstate
            || mc.currentScreen != null
            || !held()
            || !GuiScreen.isCtrlKeyDown()) return;
        ItemStack held = mc.thePlayer.getHeldItem();
        boolean saved = BlueprintTool.tag(held)
            .hasKey("data");
        if (!saved && BlueprintTool.regionMode(held) && BlueprintTool.start(held, mc.thePlayer.dimension) != null)
            return;
        // Consume the mouse press before vanilla sends its block/air use packet. Holding the button
        // must not also open a confirmation screen or repeatedly toggle the projection.
        event.setCanceled(true);
        KeyBinding.setKeyBindState(event.button - 100, false);
        BlueprintNetwork
            .request(!saved && BlueprintTool.regionMode(held) ? 13 : 12, mc.thePlayer.inventory.currentItem);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        boolean undoPressed = Keyboard.isKeyDown(Keyboard.KEY_Z);
        boolean undo = undoPressed && !undoDown;
        undoDown = undoPressed;
        if (undo && held() && mc.currentScreen == null && GuiScreen.isCtrlKeyDown())
            BlueprintNetwork.request(14, mc.thePlayer.inventory.currentItem);
        if (!held()) {
            data = null;
            encoded = new byte[0];
            glyphs.clear();
            textures.clear();
            visible.clear();
            summary = new NBTTagCompound();
            cachedRotation = -1;
            renderFailed = false;
            return;
        }
        ticks++;
        ItemStack held = mc.thePlayer.getHeldItem();
        byte[] next = BlueprintTool.canProject(held) ? BlueprintTool.tag(held)
            .getByteArray("data") : new byte[0];
        if (!Arrays.equals(encoded, next)) {
            encoded = Arrays.copyOf(next, next.length);
            data = null;
            glyphs.clear();
            textures.clear();
            visible.clear();
            summary = new NBTTagCompound();
            cachedRotation = -1;
            renderFailed = false;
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
        int interval = Math.max(10, Math.min(60, (data.cells.size() + 16383) / 16384 * 10));
        if (ticks % interval == 0) BlueprintNetwork.request(-1, mc.thePlayer.inventory.currentItem);
    }

    private BlockPos anchor() {
        return anchor(BlueprintTool.projectionRotation(mc.thePlayer, mc.thePlayer.getHeldItem(), data));
    }

    private BlockPos anchor(int rotation) {
        if (mc.currentScreen instanceof GuiBlueprint gui && gui.projectionAnchor() != null)
            return gui.projectionAnchor();
        return BlueprintTool.anchor(mc.thePlayer, mc.thePlayer.getHeldItem(), data, rotation);
    }

    private void rebuild(int rotation) {
        glyphs.clear();
        for (BlueprintData.Cell cell : data.cells) if (!cell.air())
            glyphs.add(new Glyph(cell, rotation, data.rotatedPosition(cell.relative, rotation), textures));
        cachedRotation = rotation;
        inspected = null;
    }

    private void inspect(BlockPos origin) {
        for (Glyph glyph : glyphs) {
            BlockPos p = new BlockPos(
                origin.x + glyph.relative.x,
                origin.y + glyph.relative.y,
                origin.z + glyph.relative.z);
            if (!origin.equals(inspected))
                glyph.bounds = AxisAlignedBB.getBoundingBox(p.x, p.y, p.z, p.x + 1, p.y + 1, p.z + 1);
            glyph.hidden = false;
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
            // Frustrum reads the current GL matrices and separately subtracts setPosition() from world boxes.
            // Snapshot before translating the render matrix, or the camera position is applied twice.
            Frustrum frustum = new Frustrum();
            frustum.setPosition(x, y, z);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glTranslatef((float) -x, (float) -y, (float) -z);
            if (data == null) {
                BlockPos first = BlueprintTool.start(mc.thePlayer.getHeldItem(), mc.thePlayer.dimension);
                if (first == null || !BlueprintTool.regionMode(mc.thePlayer.getHeldItem())) return;
                BlockPos last = BlueprintTool.regionPoint(mc.thePlayer);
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
            BlockPos origin = anchor(rotation);
            if (!origin.equals(inspected) || ticks - inspectedTick >= 10) inspect(origin);
            visible.clear();
            for (Glyph glyph : glyphs) {
                if (glyph.hidden) continue;
                int px = origin.x + glyph.relative.x, py = origin.y + glyph.relative.y,
                    pz = origin.z + glyph.relative.z;
                if (!frustum.isBoundingBoxInFrustum(glyph.bounds)) continue;
                glyph.distance = (px + 0.5 - x) * (px + 0.5 - x) + (py + 0.5 - y) * (py + 0.5 - y)
                    + (pz + 0.5 - z) * (pz + 0.5 - z);
                visible.add(glyph);
            }
            visible.sort(
                Comparator.comparingDouble((Glyph glyph) -> glyph.distance)
                    .reversed());
            mc.getTextureManager()
                .bindTexture(TextureMap.locationBlocksTexture);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(true);
            int alpha = Math.max(0, Math.min(255, ConfigurationHandler.INSTANCE.getHintTransparency()));
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            try {
                t.setBrightness(15728880);
                for (Glyph glyph : visible) {
                    if (glyph.hidden || glyph.cell.air()) continue;
                    BlockPos p = new BlockPos(
                        origin.x + glyph.relative.x,
                        origin.y + glyph.relative.y,
                        origin.z + glyph.relative.z);
                    texturedCube(t, p, glyph.faces, alpha);
                }
            } finally {
                t.draw();
            }
            state.disableTextures();
            GL11.glDepthMask(false);
            GL11.glLineWidth(1.25F);
            t.startDrawing(GL11.GL_LINES);
            try {
                for (Glyph glyph : visible) {
                    if (glyph.hidden) continue;
                    BlockPos p = new BlockPos(
                        origin.x + glyph.relative.x,
                        origin.y + glyph.relative.y,
                        origin.z + glyph.relative.z);
                    vertices(
                        t,
                        p.x + (glyph.cell.air() ? 0.002 : 0.248),
                        p.y + (glyph.cell.air() ? 0.002 : 0.248),
                        p.z + (glyph.cell.air() ? 0.002 : 0.248),
                        p.x + (glyph.cell.air() ? 0.998 : 0.752),
                        p.y + (glyph.cell.air() ? 0.998 : 0.752),
                        p.z + (glyph.cell.air() ? 0.998 : 0.752),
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
            String operation = BlueprintTool.operation(mc.thePlayer.getHeldItem())
                .key();
            first = tr("operation_" + operation) + " · "
                + tr(BlueprintTool.regionMode(mc.thePlayer.getHeldItem()) ? "mode_region" : "mode_machine");
            second = start == null ? tr(
                BlueprintTool.regionMode(mc.thePlayer.getHeldItem()) ? "region_start_hint"
                    : "operation_hint_" + operation)
                : tr("select_end") + " " + start;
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
                    second = BlueprintSummary.errorText(summary);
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

    private static void texturedCube(Tessellator t, BlockPos p, List<BlueprintGhostTextures.Layer>[] faces, int alpha) {
        for (int i = 0; i < 6; i++) {
            float shade = i == 1 ? 1 : i == 0 ? 0.65F : i < 4 ? 0.9F : 0.8F;
            for (BlueprintGhostTextures.Layer layer : faces[i]) {
                int r = (int) ((layer.color >> 16 & 255) * shade * 0.9F);
                int g = (int) ((layer.color >> 8 & 255) * shade * 0.95F);
                int b = (int) ((layer.color & 255) * shade);
                t.setColorRGBA(r, g, b, alpha);
                for (int j = 0; j < 4; j++) {
                    int[] corner = CORNERS[FACES[i][j]];
                    int u = i < 2 ? corner[0]
                        : i == 2 ? 1 - corner[0] : i == 3 ? corner[0] : i == 4 ? corner[2] : 1 - corner[2];
                    int v = i == 0 ? 1 - corner[2] : i == 1 ? corner[2] : 1 - corner[1];
                    t.addVertexWithUV(
                        p.x + 0.25 + corner[0] * 0.5,
                        p.y + 0.25 + corner[1] * 0.5,
                        p.z + 0.25 + corner[2] * 0.5,
                        u == 0 ? layer.icon.getMinU() : layer.icon.getMaxU(),
                        v == 0 ? layer.icon.getMinV() : layer.icon.getMaxV());
                }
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
        final List<BlueprintGhostTextures.Layer>[] faces;
        int color = 0x88D8FF;
        boolean hidden;
        double distance;
        AxisAlignedBB bounds;

        Glyph(BlueprintData.Cell source, int rotation, BlockPos relative,
            Map<String, List<BlueprintGhostTextures.Layer>[]> textures) {
            cell = dev.gtnh.factoryautomation.blueprint.BlueprintState.rotated(source, rotation);
            this.relative = relative;
            NBTTagCompound config = cell.settings.getCompoundTag("config");
            for (String key : new String[] { "mFacing", "mMainFacing" }) if (config.hasKey(key))
                config.setByte(key, (byte) BlueprintGeometry.facing(config.getByte(key), rotation));
            faces = cell.air() ? null
                : textures
                    .computeIfAbsent(BlueprintGhostTextures.key(cell), key -> BlueprintGhostTextures.create(cell));
        }
    }
}
