package dev.gtnh.factoryautomation.client;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.network.ToolBagSnapshot;
import dev.gtnh.factoryautomation.toolbag.ToolBagWheel;

/** Hold the key, point at a sector and release. This screen never pauses or changes global time. */
@SideOnly(Side.CLIENT)
public final class ToolBagRadialScreen extends GuiScreen {

    private final ToolBagClient controls;
    private final int request;
    private final Set<Integer> failedIcons = new HashSet<>();
    private ItemStack[] items;
    private ToolBagWheel wheel;
    private int selected;
    private int hover = ToolBagWheel.CENTER;
    private boolean finished;

    public ToolBagRadialScreen(ToolBagClient controls, ToolBagSnapshot snapshot) {
        this.controls = controls;
        request = snapshot.request;
        receive(snapshot);
    }

    public int request() {
        return request;
    }

    public void receive(ToolBagSnapshot snapshot) {
        int page = wheel == null ? 0 : wheel.page();
        items = snapshot.items();
        wheel = new ToolBagWheel(items);
        for (int i = 0; i < page && i < wheel.pageCount(); i++) wheel.turn(1);
        selected = snapshot.selectedSlot;
    }

    @Override
    public void initGui() {
        Mouse.setCursorPosition(mc.displayWidth / 2, mc.displayHeight / 2);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void updateScreen() {
        if (!Display.isActive() || mc.thePlayer == null || mc.thePlayer.isDead) finish(false);
        else if (!controls.keyDown()) finish(true);
    }

    private int centerRadius() {
        return 26;
    }

    private int radius() {
        return Math.max(52, Math.min(110, Math.min(width, height) / 2 - 42));
    }

    private void updateHover(int x, int y) {
        hover = wheel.hover(x - width / 2.0, y - height / 2.0, centerRadius());
    }

    private void finish(boolean choose) {
        if (finished) return;
        finished = true;
        if (choose) {
            updateHover(Mouse.getX() * width / mc.displayWidth, height - Mouse.getY() * height / mc.displayHeight - 1);
            if (hover != ToolBagWheel.NONE) controls.release(request, hover);
            else controls.cancel(request);
        } else controls.cancel(request);
        mc.displayGuiScreen(null);
        mc.setIngameFocus();
    }

    @Override
    protected void keyTyped(char typed, int code) {
        if (code == Keyboard.KEY_ESCAPE) finish(false);
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int scroll = Mouse.getEventDWheel();
        if (scroll != 0) wheel.turn(scroll > 0 ? -1 : 1);
    }

    @Override
    public void onGuiClosed() {
        if (!finished) controls.cancel(request);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (!controls.keyDown()) {
            finish(true);
            return;
        }
        updateHover(mouseX, mouseY);
        int cx = width / 2;
        int cy = height / 2;
        int outer = radius();
        drawRect(0, 0, width, height, 0x70202A30);
        try (PreviewRenderState state = new PreviewRenderState()) {
            state.disableTextures();
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            for (int i = 0; i < wheel.count(); i++) {
                int slot = wheel.slot(i);
                double half = Math.PI / wheel.count();
                double gap = Math.min(0.016, half / 4);
                double angle = wheel.angle(i);
                int color = slot == hover ? 0xD24D998C : slot == selected ? 0xCC345B5C : 0xC01B2A30;
                arc(cx, cy, centerRadius() + 4, outer, angle - half + gap, angle + half - gap, color);
                arc(
                    cx,
                    cy,
                    outer - 2,
                    outer,
                    angle - half + gap,
                    angle + half - gap,
                    slot == hover ? 0xFF9EFFE2 : 0xC064838D);
            }
            arc(cx, cy, 0, centerRadius(), 0, Math.PI * 2, hover == ToolBagWheel.CENTER ? 0xDC466C71 : 0xDC18282E);
        }
        double iconRadius = (centerRadius() + outer) / 2.0 + 4;
        for (int i = 0; i < wheel.count(); i++) {
            int slot = wheel.slot(i);
            double angle = wheel.angle(i);
            renderIcon(
                items[slot],
                slot,
                cx + (int) (Math.cos(angle) * iconRadius) - 8,
                cy + (int) (Math.sin(angle) * iconRadius) - 8);
        }
        renderIcon(new ItemStack(FactoryAutomation.toolBag), -1, cx - 8, cy - 12);
        drawCenteredString(fontRendererObj, text("return"), cx, cy + 8, 0xDCECEF);
        drawCenteredString(fontRendererObj, text("title"), cx, cy - outer - 25, 0x96F4D6);
        String name = hover >= 0 ? items[hover].getDisplayName() : text("return");
        drawCenteredString(
            fontRendererObj,
            fontRendererObj.trimStringToWidth(name, width - 20),
            cx,
            cy + outer + 12,
            0xFFFFFF);
        drawCenteredString(
            fontRendererObj,
            StatCollector.translateToLocalFormatted(
                "factoryautomation.tool_bag.wheel_help",
                controls.keyName(),
                wheel.page() + 1,
                wheel.pageCount()),
            cx,
            cy + outer + 25,
            0xCCDDE1);
        if (wheel.count() == 0) drawCenteredString(fontRendererObj, text("empty"), cx, cy - 45, 0xF2C38E);
    }

    private static String text(String suffix) {
        return StatCollector.translateToLocal("factoryautomation.tool_bag." + suffix);
    }

    private void renderIcon(ItemStack stack, int slot, int x, int y) {
        if (failedIcons.contains(slot)) {
            drawCenteredString(fontRendererObj, "?", x + 8, y + 4, 0xFFFFFF);
            return;
        }
        float previousZ = itemRender.zLevel;
        try (PreviewRenderState state = new PreviewRenderState()) {
            GL11.glEnable(GL12.GL_RESCALE_NORMAL);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(true);
            GL11.glColor4f(1, 1, 1, 1);
            RenderHelper.enableGUIStandardItemLighting();
            itemRender.renderItemAndEffectIntoGUI(fontRendererObj, mc.getTextureManager(), stack, x, y);
            itemRender.renderItemOverlayIntoGUI(fontRendererObj, mc.getTextureManager(), stack, x, y);
        } catch (RuntimeException e) {
            failedIcons.add(slot);
            FactoryAutomation.LOG.warn("Could not render tool bag wheel item {}", stack, e);
        } finally {
            itemRender.zLevel = previousZ;
        }
    }

    private static void arc(int x, int y, double inner, double outer, double start, double end, int color) {
        Tessellator t = Tessellator.instance;
        int segments = Math.max(2, (int) Math.ceil((end - start) * 18));
        t.startDrawingQuads();
        t.setColorRGBA_I(color & 0xFFFFFF, color >>> 24);
        for (int i = 0; i < segments; i++) {
            double a = start + (end - start) * i / segments;
            double b = start + (end - start) * (i + 1) / segments;
            t.addVertex(x + Math.cos(a) * inner, y + Math.sin(a) * inner, 0);
            t.addVertex(x + Math.cos(a) * outer, y + Math.sin(a) * outer, 0);
            t.addVertex(x + Math.cos(b) * outer, y + Math.sin(b) * outer, 0);
            t.addVertex(x + Math.cos(b) * inner, y + Math.sin(b) * inner, 0);
        }
        t.draw();
    }
}
