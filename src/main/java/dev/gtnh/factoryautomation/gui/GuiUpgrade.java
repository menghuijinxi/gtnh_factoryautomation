package dev.gtnh.factoryautomation.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.upgrade.UpgradeFailure;

@SideOnly(Side.CLIENT)
public final class GuiUpgrade extends GuiContainer {

    private final ContainerUpgrade container;
    private GuiButton confirm;
    private GuiButton single;
    private GuiButton connected;

    public GuiUpgrade(ContainerUpgrade container) {
        super(container);
        this.container = container;
        xSize = 320;
        ySize = 240;
    }

    @Override
    public void initGui() {
        super.initGui();
        buttonList.clear();
        single = button(ContainerUpgrade.SINGLE, 20, 105, 135, "single");
        connected = button(ContainerUpgrade.CONNECTED, 165, 105, 135, "connected");
        confirm = button(ContainerUpgrade.CONFIRM, 20, 214, 132, "confirm");
        button(ContainerUpgrade.REFRESH, 160, 214, 80, "refresh");
        button(ContainerUpgrade.CLOSE, 248, 214, 52, "close");
    }

    private GuiButton button(int id, int x, int y, int width, String key) {
        GuiButton button = new GuiButton(id, guiLeft + x, guiTop + y, width, 20, text(key));
        buttonList.add(button);
        return button;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.enabled) mc.playerController.sendEnchantPacket(container.windowId, button.id);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        confirm.displayString = StatCollector.translateToLocalFormatted(
            "factoryautomation.gui.confirm_mode",
            StatCollector.translateToLocal(operationKey()));
        confirm.enabled = container.status() == UpgradeFailure.READY && container.count() > 0
            && (container.creative() || container.available() >= container.count());
        single.enabled = container.connected();
        connected.enabled = !container.connected();
        super.drawScreen(mouseX, mouseY, partialTicks);
        if (container.glass() && mouseX >= guiLeft + 186
            && mouseX < guiLeft + 202
            && mouseY >= guiTop + 48
            && mouseY < guiTop + 64) {
            List<String> lines = new ArrayList<>();
            lines.add(text("material_list"));
            if (container.creative()) lines.add(text("creative"));
            for (int i = 0; i < Math.min(container.materialTypes(), ContainerUpgrade.MAX_MATERIAL_TYPES); i++) {
                ItemStack stack = container.icon(i + 2);
                if (stack != null) lines.add(stack.getDisplayName() + " × " + container.materialCount(i));
            }
            if (container.materialTypes() > ContainerUpgrade.MAX_MATERIAL_TYPES) lines.add("...");
            drawHoveringText(lines, mouseX, mouseY, fontRendererObj);
        }
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xFF172430);
        drawRect(guiLeft + 2, guiTop + 2, guiLeft + xSize - 2, guiTop + ySize - 2, 0xFF223746);
        for (int x : new int[] { 19, 185 }) {
            drawRect(guiLeft + x, guiTop + 47, guiLeft + x + 18, guiTop + 65, 0xFF101B24);
        }
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1, 1, 1, 1);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        fontRendererObj.drawString(
            StatCollector.translateToLocalFormatted(
                container.energyAxis() == null ? "factoryautomation.gui.title_mode"
                    : "factoryautomation.gui.title_energy_axis",
                StatCollector.translateToLocal(operationKey()),
                container.energyAxis() == null ? ""
                    : StatCollector.translateToLocal(
                        container.energyAxis()
                            .translationKey())),
            20,
            15,
            0xE6F4FF);
        fontRendererObj.drawString(text("source"), 20, 34, 0xA6BECE);
        fontRendererObj.drawString(text("target"), 186, 34, 0xA6BECE);
        fontRendererObj.drawString("->", 151, 53, 0x65D8BE);
        name(container.icon(0), 20);
        name(container.icon(1), 186);
        fontRendererObj.drawString(
            container.connected()
                ? StatCollector.translateToLocalFormatted(
                    "factoryautomation.gui.count_chain",
                    container.count(),
                    container.chainRadius())
                : StatCollector.translateToLocalFormatted("factoryautomation.gui.count", container.count()),
            20,
            135,
            0xE6F4FF);
        String materials = container.creative() ? text("creative")
            : StatCollector.translateToLocalFormatted(
                container.glass() ? "factoryautomation.gui.glass_materials" : "factoryautomation.gui.materials",
                container.count(),
                container.available(),
                container.materialTypes());
        fontRendererObj.drawString(materials, 20, 149, 0xA6BECE);
        UpgradeFailure status = container.status();
        if (status == UpgradeFailure.READY && !container.creative() && container.available() < container.count()) {
            status = UpgradeFailure.MATERIALS;
        }
        fontRendererObj.drawSplitString(
            StatCollector.translateToLocal(
                status == UpgradeFailure.READY && container.glass() ? "factoryautomation.gui.glass_ready"
                    : status.translationKey()),
            20,
            168,
            280,
            status == UpgradeFailure.READY ? 0x65D8BE : 0xFFCB8A);
        fontRendererObj.drawString(container.creative() ? text("creative_return") : text("return"), 20, 200, 0xA6BECE);
    }

    private void name(ItemStack stack, int x) {
        String name = stack == null ? text("none") : stack.getDisplayName();
        List<String> lines = fontRendererObj.listFormattedStringToWidth(name, 114);
        for (int i = 0; i < Math.min(3, lines.size()); i++) {
            String line = lines.get(i);
            if (i == 2 && lines.size() > 3) line = fontRendererObj.trimStringToWidth(line, 102) + "...";
            fontRendererObj.drawString(line, x, 73 + 9 * i, 0xE6F4FF);
        }
    }

    private static String text(String key) {
        return StatCollector.translateToLocal("factoryautomation.gui." + key);
    }

    private String operationKey() {
        return container.energyAxis() == null ? container.direction()
            .translationKey()
            : container.energyAxis()
                .operationKey(container.direction());
    }
}
