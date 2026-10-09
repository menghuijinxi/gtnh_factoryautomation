package dev.gtnh.factoryautomation.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.util.StatCollector;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.item.ToolSettings;
import dev.gtnh.factoryautomation.upgrade.ConnectedScan;

@SideOnly(Side.CLIENT)
public final class GuiSettings extends GuiContainer {

    private final ContainerSettings container;
    private GuiButton confirmation;
    private GuiButton preview;
    private GuiButton mode;
    private GuiButton energyAxis;
    private GuiButton radiusDecrease;
    private GuiButton radiusIncrease;

    public GuiSettings(ContainerSettings container) {
        super(container);
        this.container = container;
        xSize = 320;
        ySize = 266;
    }

    @Override
    public void initGui() {
        super.initGui();
        buttonList.clear();
        confirmation = button(ContainerSettings.CONFIRM, 37);
        preview = button(ContainerSettings.PREVIEW, 65);
        mode = button(ContainerSettings.MODE, 93);
        energyAxis = button(ContainerSettings.ENERGY_AXIS, 121);
        radiusDecrease = new GuiButton(ContainerSettings.RADIUS_DECREASE, guiLeft + 20, guiTop + 149, 30, 20, "-");
        radiusIncrease = new GuiButton(ContainerSettings.RADIUS_INCREASE, guiLeft + 270, guiTop + 149, 30, 20, "+");
        buttonList.add(radiusDecrease);
        buttonList.add(radiusIncrease);
        buttonList.add(
            new GuiButton(
                ContainerSettings.CLOSE,
                guiLeft + 110,
                guiTop + 240,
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
        energyAxis.displayString = StatCollector.translateToLocalFormatted(
            "factoryautomation.settings.energy_axis",
            StatCollector.translateToLocal(
                settings.energyAxis()
                    .translationKey()));
        radiusDecrease.enabled = settings.chainRadius() > ConnectedScan.MIN_CHAIN_RADIUS;
        radiusIncrease.enabled = settings.chainRadius() < ConnectedScan.MAX_CHAIN_RADIUS;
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
        fontRendererObj.drawSplitString(
            StatCollector.translateToLocal(
                container.settings()
                    .energyAxis() == dev.gtnh.factoryautomation.upgrade.EnergyUpgradeAxis.CONNECTION
                        ? "factoryautomation.settings.help_connection"
                        : "factoryautomation.settings.help"),
            20,
            178,
            280,
            0xA6BECE);
        String radius = StatCollector.translateToLocalFormatted(
            "factoryautomation.settings.radius",
            container.settings()
                .chainRadius());
        fontRendererObj.drawString(radius, (xSize - fontRendererObj.getStringWidth(radius)) / 2, 155, 0xE6F4FF);
        fontRendererObj.drawSplitString(
            StatCollector.translateToLocal("factoryautomation.settings.radius_help"),
            20,
            204,
            280,
            0xA6BECE);
        fontRendererObj.drawString(
            StatCollector.translateToLocalFormatted(
                "factoryautomation.settings.scope",
                StatCollector.translateToLocal(
                    "factoryautomation.gui." + (container.settings()
                        .connected() ? "connected" : "single"))),
            20,
            226,
            0x65D8BE);
    }
}
