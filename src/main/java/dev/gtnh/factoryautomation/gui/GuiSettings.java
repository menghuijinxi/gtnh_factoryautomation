package dev.gtnh.factoryautomation.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.util.StatCollector;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.item.ToolSettings;

@SideOnly(Side.CLIENT)
public final class GuiSettings extends GuiContainer {

    private final ContainerSettings container;
    private GuiButton confirmation;
    private GuiButton preview;
    private GuiButton mode;

    public GuiSettings(ContainerSettings container) {
        super(container);
        this.container = container;
        xSize = 320;
        ySize = 210;
    }

    @Override
    public void initGui() {
        super.initGui();
        buttonList.clear();
        confirmation = button(ContainerSettings.CONFIRM, 37);
        preview = button(ContainerSettings.PREVIEW, 65);
        mode = button(ContainerSettings.MODE, 93);
        buttonList.add(
            new GuiButton(
                ContainerSettings.CLOSE,
                guiLeft + 110,
                guiTop + 180,
                100,
                20,
                StatCollector.translateToLocal("factoryautomation.settings.done")));
    }

    private GuiButton button(int id, int y) {
        GuiButton button = new GuiButton(id, guiLeft + 20, guiTop + y, 280, 20, "");
        buttonList.add(button);
        return button;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        ToolSettings settings = container.settings();
        confirmation.displayString = label("confirmation", settings.confirm());
        preview.displayString = label("preview", settings.preview());
        mode.displayString = StatCollector.translateToLocalFormatted(
            "factoryautomation.settings.mode",
            StatCollector.translateToLocal(
                settings.direction()
                    .translationKey()));
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private static String label(String key, boolean enabled) {
        return StatCollector.translateToLocalFormatted(
            "factoryautomation.settings." + key,
            StatCollector.translateToLocal("factoryautomation.settings." + (enabled ? "on" : "off")));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.enabled) mc.playerController.sendEnchantPacket(container.windowId, button.id);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xFF172430);
        drawRect(guiLeft + 2, guiTop + 2, guiLeft + xSize - 2, guiTop + ySize - 2, 0xFF223746);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        fontRendererObj
            .drawString(StatCollector.translateToLocal("factoryautomation.settings.title"), 20, 15, 0xE6F4FF);
        fontRendererObj
            .drawSplitString(StatCollector.translateToLocal("factoryautomation.settings.help"), 20, 126, 280, 0xA6BECE);
        fontRendererObj.drawString(
            StatCollector.translateToLocalFormatted(
                "factoryautomation.settings.scope",
                StatCollector.translateToLocal(
                    "factoryautomation.gui." + (container.settings()
                        .connected() ? "connected" : "single"))),
            20,
            161,
            0x65D8BE);
    }
}
