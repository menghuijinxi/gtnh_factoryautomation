package dev.gtnh.factoryautomation.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.item.ToolSettings;
import dev.gtnh.factoryautomation.network.PreviewNetwork;
import dev.gtnh.factoryautomation.network.PreviewQuery;
import dev.gtnh.factoryautomation.network.PreviewResponse;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import dev.gtnh.factoryautomation.upgrade.DetectionResult;
import dev.gtnh.factoryautomation.upgrade.EnergyUpgradeAxis;
import dev.gtnh.factoryautomation.upgrade.GregTechUpgradeDetector;
import dev.gtnh.factoryautomation.upgrade.PenetratingTarget;
import dev.gtnh.factoryautomation.upgrade.UpgradeDirection;
import dev.gtnh.factoryautomation.upgrade.UpgradeException;
import dev.gtnh.factoryautomation.upgrade.UpgradeFailure;
import dev.gtnh.factoryautomation.upgrade.UpgradeTargetSelection;
import dev.gtnh.factoryautomation.upgrade.WorldUpgradeSelection;

/** Advisory target HUD and selection wireframes. No target models or temporary machine instances. */
@SideOnly(Side.CLIENT)
public final class TargetPreviewOverlay {

    private final Minecraft mc = Minecraft.getMinecraft();
    private final RenderItem itemRenderer = new RenderItem();
    private GregTechUpgradeDetector detector;
    private World cachedWorld;
    private BlockPos position;
    private String signature;
    private ItemStack targetItem;
    private UpgradeDirection direction;
    private EnergyUpgradeAxis energyAxis;
    private boolean connected;
    private int chainRadius;
    private int penetration;
    private List<AxisAlignedBB> outlines = Collections.emptyList();
    private int selectedCount;
    private int scanTicks;
    private UpgradeFailure selectionStatus = UpgradeFailure.READY;
    private boolean iconFailed;
    private boolean outlineFailed;
    private final PreviewQuery query = new PreviewQuery();
    private PreviewResponse materials;
    private int queryTicks;
    private int responseTicks;
    private int settingsFlags;
    private int selectedSlot;

    public void setDetector(GregTechUpgradeDetector detector) {
        this.detector = detector;
    }

    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (queryTicks > 0) queryTicks--;
        if (materials != null && ++responseTicks > 40) materials = null;
        try {
            updatePreview();
        } catch (RuntimeException e) {
            clear();
            FactoryAutomation.LOG.debug("Could not update target HUD preview", e);
        }
    }

    private void updatePreview() {
        if (!enabled() || detector == null) {
            clear();
            return;
        }
        MovingObjectPosition hit = currentHit();
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || !mc.theWorld.blockExists(hit.blockX, hit.blockY, hit.blockZ)) {
            clear();
            return;
        }
        ToolSettings settings = ToolSettings.read(mc.thePlayer.getHeldItem());
        UpgradeDirection mode = settings.direction();
        DetectionResult result = detector
            .detect(mc.theWorld, hit.blockX, hit.blockY, hit.blockZ, mode, settings.energyAxis());
        UpgradeTargetSelection initial = UpgradeTargetSelection.preview(
            detector.getTargetGrades(result, mode, settings.energyAxis()),
            detector::getTargetOptions,
            0,
            true,
            () -> null);
        if (initial == null) {
            clear();
            return;
        }
        // This is only an initial example. Server stock selection uses the whole group and remote sources.
        ItemStack target = initial.materials.displayTarget();
        if (target == null || !(target.getItem() instanceof ItemBlock)) {
            clear();
            return;
        }
        BlockPos p = new BlockPos(hit.blockX, hit.blockY, hit.blockZ);
        String nextSignature = result.getSource()
            .getKey() + "|"
            + mode;
        boolean sameTarget = mc.theWorld == cachedWorld && p.equals(position)
            && nextSignature.equals(signature)
            && settingsFlags == settings.flags()
            && chainRadius == settings.chainRadius()
            && penetration == settings.penetration()
            && selectedSlot == mc.thePlayer.inventory.currentItem;
        if (!sameTarget) {
            clear();
            cachedWorld = mc.theWorld;
            position = p;
            signature = nextSignature;
            direction = mode;
            energyAxis = detector.isEnergyHatch(result) ? settings.energyAxis() : null;
            connected = settings.connected();
            chainRadius = settings.chainRadius();
            penetration = settings.penetration();
            targetItem = target;
            settingsFlags = settings.flags();
            selectedSlot = mc.thePlayer.inventory.currentItem;
        }
        if (materials == null) targetItem = target;
        if (queryTicks == 0) {
            PreviewNetwork.request(
                query.request(mc.thePlayer.dimension, position, settingsFlags, selectedSlot, chainRadius, penetration));
            queryTicks = 10;
        }
        if (sameTarget && --scanTicks > 0) return;
        // Refresh stationary targets four times per second; changing the target/scope refreshes immediately.
        scanTicks = 5;
        updateSelection(
            result.getSource()
                .getKey());
    }

    public void receive(PreviewResponse response) {
        if (!visible() || !query.accepts(
            response,
            mc.thePlayer.dimension,
            position,
            ToolSettings.read(mc.thePlayer.getHeldItem())
                .flags(),
            mc.thePlayer.inventory.currentItem,
            ToolSettings.read(mc.thePlayer.getHeldItem())
                .chainRadius(),
            ToolSettings.read(mc.thePlayer.getHeldItem())
                .penetration()))
            return;
        materials = response;
        responseTicks = 0;
        if (response.target != null && response.target.getItem() instanceof ItemBlock) targetItem = response.target;
    }

    private void updateSelection(String sourceKey) {
        outlines = Collections.emptyList();
        selectedCount = 0;
        try {
            List<BlockPos> positions = WorldUpgradeSelection
                .scan(mc.theWorld, detector, position, sourceKey, connected, chainRadius);
            List<AxisAlignedBB> boxes = new ArrayList<>(positions.size());
            for (BlockPos p : positions) {
                Block block = mc.theWorld.getBlock(p.x, p.y, p.z);
                block.setBlockBoundsBasedOnState(mc.theWorld, p.x, p.y, p.z);
                AxisAlignedBB box = block.getSelectedBoundingBoxFromPool(mc.theWorld, p.x, p.y, p.z);
                if (box != null) boxes.add(box.expand(0.004, 0.004, 0.004));
            }
            outlines = boxes;
            selectedCount = positions.size();
            selectionStatus = UpgradeFailure.READY;
        } catch (UpgradeException e) {
            // A partial component must never be shown as a complete affected count or executable outline.
            selectionStatus = e.failure;
        }
    }

    private boolean enabled() {
        if (mc.theWorld == null || mc.thePlayer == null || mc.currentScreen != null) return false;
        ItemStack held = mc.thePlayer.getHeldItem();
        return held != null && held.getItem() == FactoryAutomation.commandItem
            && ToolSettings.read(held)
                .preview();
    }

    private boolean visible() {
        if (!enabled() || targetItem == null || cachedWorld != mc.theWorld) return false;
        MovingObjectPosition hit = currentHit();
        return hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
            && position.x == hit.blockX
            && position.y == hit.blockY
            && position.z == hit.blockZ
            && direction == ToolSettings.read(mc.thePlayer.getHeldItem())
                .direction()
            && settingsFlags == ToolSettings.read(mc.thePlayer.getHeldItem())
                .flags()
            && connected == ToolSettings.read(mc.thePlayer.getHeldItem())
                .connected()
            && chainRadius == ToolSettings.read(mc.thePlayer.getHeldItem())
                .chainRadius()
            && penetration == ToolSettings.read(mc.thePlayer.getHeldItem())
                .penetration();
    }

    private MovingObjectPosition currentHit() {
        MovingObjectPosition surface = mc.objectMouseOver;
        if (surface == null || surface.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return null;
        ToolSettings settings = ToolSettings.read(mc.thePlayer.getHeldItem());
        return settings.penetration() == 0 ? surface
            : PenetratingTarget.trace(
                mc.theWorld,
                mc.thePlayer.getPosition(1),
                mc.thePlayer.getLook(1),
                mc.playerController.getBlockReachDistance(),
                settings,
                detector);
    }

    @SubscribeEvent
    public void renderOutlines(RenderWorldLastEvent event) {
        if (!visible() || mc.gameSettings.hideGUI || outlines.isEmpty() || outlineFailed) return;
        Entity camera = mc.renderViewEntity;
        if (camera == null) return;
        double cameraX = camera.lastTickPosX + (camera.posX - camera.lastTickPosX) * event.partialTicks;
        double cameraY = camera.lastTickPosY + (camera.posY - camera.lastTickPosY) * event.partialTicks;
        double cameraZ = camera.lastTickPosZ + (camera.posZ - camera.lastTickPosZ) * event.partialTicks;
        try (PreviewRenderState state = new PreviewRenderState()) {
            state.disableTextures();
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            // Faint hidden edges expose the group shape; visible edges use a stronger line.
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glLineWidth(1.0F);
            drawOutlines(cameraX, cameraY, cameraZ, 45);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glLineWidth(1.5F);
            drawOutlines(cameraX, cameraY, cameraZ, 220);
        } catch (RuntimeException e) {
            outlineFailed = true;
            FactoryAutomation.LOG.warn("Could not render selection outlines at {}", position, e);
        }
    }

    private void drawOutlines(double cameraX, double cameraY, double cameraZ, int alpha) {
        Tessellator t = Tessellator.instance;
        t.startDrawing(GL11.GL_LINES);
        try {
            t.setColorRGBA_I(direction == UpgradeDirection.UPGRADE ? 0xB7F3F1 : 0xFFD7A4, alpha);
            for (AxisAlignedBB box : outlines) {
                double x1 = box.minX - cameraX;
                double y1 = box.minY - cameraY;
                double z1 = box.minZ - cameraZ;
                double x2 = box.maxX - cameraX;
                double y2 = box.maxY - cameraY;
                double z2 = box.maxZ - cameraZ;
                horizontalEdges(t, x1, y1, z1, x2, z2);
                horizontalEdges(t, x1, y2, z1, x2, z2);
                edge(t, x1, y1, z1, x1, y2, z1);
                edge(t, x2, y1, z1, x2, y2, z1);
                edge(t, x2, y1, z2, x2, y2, z2);
                edge(t, x1, y1, z2, x1, y2, z2);
            }
        } finally {
            t.draw();
        }
    }

    private static void horizontalEdges(Tessellator t, double x1, double y, double z1, double x2, double z2) {
        edge(t, x1, y, z1, x2, y, z1);
        edge(t, x2, y, z1, x2, y, z2);
        edge(t, x2, y, z2, x1, y, z2);
        edge(t, x1, y, z2, x1, y, z1);
    }

    private static void edge(Tessellator t, double x1, double y1, double z1, double x2, double y2, double z2) {
        t.addVertex(x1, y1, z1);
        t.addVertex(x2, y2, z2);
    }

    @SubscribeEvent
    public void renderLabel(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || !visible() || mc.gameSettings.hideGUI) return;
        try (PreviewRenderState state = new PreviewRenderState()) {
            drawLabel(event);
        }
    }

    private void drawLabel(RenderGameOverlayEvent.Post event) {
        String name = StatCollector.translateToLocalFormatted(
            materials == null && !mc.thePlayer.capabilities.isCreativeMode ? "factoryautomation.preview.target_example"
                : "factoryautomation.preview.target",
            StatCollector
                .translateToLocal(energyAxis == null ? direction.translationKey() : energyAxis.operationKey(direction)),
            targetItem.getDisplayName());
        String count = selectionStatus == UpgradeFailure.READY ? StatCollector.translateToLocalFormatted(
            "factoryautomation.preview.count",
            materials != null && materials.failure == UpgradeFailure.READY ? materials.required : selectedCount,
            connected ? StatCollector.translateToLocalFormatted("factoryautomation.preview.chain_scope", chainRadius)
                : StatCollector.translateToLocal("factoryautomation.gui.single"))
            : StatCollector.translateToLocal("factoryautomation.preview.unknown_count");
        String hint;
        int hintColor = 0xA6BECE;
        if (selectionStatus != UpgradeFailure.READY) {
            hint = StatCollector.translateToLocal(selectionStatus.translationKey());
            hintColor = 0xFFCB8A;
        } else if (mc.thePlayer.capabilities.isCreativeMode) {
            hint = StatCollector.translateToLocal("factoryautomation.gui.creative");
            hintColor = 0x65D8BE;
        } else if (materials == null) {
            hint = StatCollector.translateToLocal("factoryautomation.preview.checking_materials");
        } else if (materials.failure != UpgradeFailure.READY) {
            hint = StatCollector.translateToLocal(materials.failure.translationKey());
            hintColor = 0xFFCB8A;
        } else if (materials.available < materials.required) {
            hint = StatCollector.translateToLocalFormatted(
                "factoryautomation.preview.missing_materials",
                materials.required,
                materials.available,
                materials.required - materials.available);
            hintColor = 0xFF8888;
        } else {
            hint = StatCollector.translateToLocalFormatted(
                "factoryautomation.preview.enough_materials",
                materials.required,
                materials.available);
            hintColor = 0x65D8BE;
        }
        int width = Math.min(
            event.resolution.getScaledWidth() - 24,
            Math.min(
                320,
                Math.max(
                    mc.fontRenderer.getStringWidth(name),
                    Math.max(mc.fontRenderer.getStringWidth(count), mc.fontRenderer.getStringWidth(hint))) + 24));
        if (width < 48) return;
        name = mc.fontRenderer.trimStringToWidth(name, width - 24);
        count = mc.fontRenderer.trimStringToWidth(count, width - 24);
        hint = mc.fontRenderer.trimStringToWidth(hint, width - 24);
        int x = (event.resolution.getScaledWidth() - width) / 2;
        int y = event.resolution.getScaledHeight() / 2 + 30;
        Gui.drawRect(x - 4, y - 4, x + width + 4, y + 34, 0xB0101B24);
        renderIcon(x, y + 7);
        mc.fontRenderer
            .drawStringWithShadow(name, x + 24, y, direction == UpgradeDirection.UPGRADE ? 0x65D8BE : 0xFFCB8A);
        mc.fontRenderer
            .drawStringWithShadow(count, x + 24, y + 11, selectionStatus == UpgradeFailure.READY ? 0xE6F4FF : 0xFFCB8A);
        mc.fontRenderer.drawStringWithShadow(hint, x + 24, y + 22, hintColor);
    }

    private void renderIcon(int x, int y) {
        if (iconFailed) return;
        // Use the same item/Forge inventory renderer as the hotbar, preserving the surrounding HUD state.
        float previousZ = itemRenderer.zLevel;
        try (PreviewRenderState state = new PreviewRenderState()) {
            GL11.glEnable(GL12.GL_RESCALE_NORMAL);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(true);
            GL11.glColor4f(1, 1, 1, 1);
            RenderHelper.enableGUIStandardItemLighting();
            itemRenderer.renderItemAndEffectIntoGUI(mc.fontRenderer, mc.getTextureManager(), targetItem, x, y);
        } catch (RuntimeException e) {
            iconFailed = true;
            FactoryAutomation.LOG.warn("Could not render target HUD icon for {}", targetItem, e);
        } finally {
            itemRenderer.zLevel = previousZ;
        }
    }

    private void clear() {
        cachedWorld = null;
        position = null;
        signature = null;
        targetItem = null;
        direction = null;
        energyAxis = null;
        connected = false;
        outlines = Collections.emptyList();
        selectedCount = 0;
        scanTicks = 0;
        selectionStatus = UpgradeFailure.READY;
        iconFailed = false;
        outlineFailed = false;
        query.clear();
        materials = null;
        responseTicks = 0;
    }
}
