package dev.gtnh.factoryautomation.mixin;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.client.gui.AEBaseGui;
import appeng.container.AEBaseContainer;
import appeng.container.implementations.ContainerInterfaceTerminal;
import appeng.container.implementations.ContainerMEMonitorable;
import dev.gtnh.factoryautomation.ae.terminal.TerminalContainer;
import dev.gtnh.factoryautomation.client.TerminalPanel;
import dev.gtnh.factoryautomation.client.TerminalScreen;

@Mixin(value = AEBaseGui.class, remap = false)
public abstract class MixinFactoryTerminalGui extends GuiContainer implements TerminalScreen {

    @Unique
    private TerminalPanel factoryautomation$panel;

    protected MixinFactoryTerminalGui(Container container) {
        super(container);
    }

    @Override
    public TerminalPanel factoryautomation$panel() {
        if (!(inventorySlots instanceof AEBaseContainer container) || !(container instanceof TerminalContainer terminal)
            || terminal.factoryautomation$terminal() == null
            || !(container instanceof ContainerMEMonitorable || container instanceof ContainerInterfaceTerminal))
            return null;
        if (factoryautomation$panel == null) factoryautomation$panel = new TerminalPanel(container);
        factoryautomation$panel.layout(width, height, guiLeft, guiTop, xSize, ySize);
        return factoryautomation$panel;
    }

    @Inject(method = "initCustomButtons", at = @At("RETURN"))
    private void factoryautomation$buttons(int xOffset, int yOffset, CallbackInfo callback) {
        TerminalPanel panel = factoryautomation$panel();
        if (panel != null) panel.initButtons(buttonList, xOffset, yOffset);
    }

    @Inject(method = "actionPerformedCustomButtons", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$action(GuiButton button, CallbackInfoReturnable<Boolean> callback) {
        TerminalPanel panel = factoryautomation$panel();
        if (panel != null && panel.action(button)) callback.setReturnValue(true);
    }

    @Inject(method = "handleMouseInput", at = @At("HEAD"), cancellable = true, remap = true)
    private void factoryautomation$mouse(CallbackInfo callback) {
        TerminalPanel panel = factoryautomation$panel();
        if (!(inventorySlots instanceof ContainerInterfaceTerminal) && panel != null && panel.mouse())
            callback.cancel();
    }

    @Inject(method = "hideItemPanelSlot", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$hideNei(GuiContainer gui, int x, int y, int width, int height,
        CallbackInfoReturnable<Boolean> callback) {
        TerminalPanel panel = factoryautomation$panel();
        if (panel != null && panel.covers(x, y, width, height)) callback.setReturnValue(true);
    }
}
