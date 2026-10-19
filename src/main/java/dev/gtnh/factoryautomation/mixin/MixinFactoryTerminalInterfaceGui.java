package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.client.gui.implementations.GuiInterfaceTerminal;
import appeng.client.gui.widgets.MEGuiTextField;
import dev.gtnh.factoryautomation.client.TerminalPanel;
import dev.gtnh.factoryautomation.client.TerminalScreen;
import dev.gtnh.factoryautomation.client.TerminalViewState;

@Mixin(value = GuiInterfaceTerminal.class, remap = false)
public abstract class MixinFactoryTerminalInterfaceGui {

    @Shadow
    @Final
    private MEGuiTextField searchFieldInputs;
    @Shadow
    @Final
    private MEGuiTextField searchFieldOutputs;
    @Shadow
    @Final
    private MEGuiTextField searchFieldNames;

    @Unique
    private TerminalViewState factoryautomation$view;

    @Inject(method = { "initGui", "onGuiClosed" }, at = @At("HEAD"), remap = true)
    private void factoryautomation$saveSearch(CallbackInfo callback) {
        if (factoryautomation$view != null) factoryautomation$view.saveSearch(searchFieldOutputs);
    }

    @Inject(method = "initGui", at = @At("RETURN"), remap = true)
    private void factoryautomation$restoreSearch(CallbackInfo callback) {
        if (((TerminalScreen) this).factoryautomation$panel() != null)
            factoryautomation$view = TerminalViewState.restore(searchFieldOutputs);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, remap = true)
    private void factoryautomation$mouse(int mouseX, int mouseY, int button, CallbackInfo callback) {
        TerminalPanel panel = ((TerminalScreen) this).factoryautomation$panel();
        if (panel != null && panel.click(mouseX, mouseY, button)) {
            searchFieldInputs.setFocused(false);
            searchFieldOutputs.setFocused(false);
            searchFieldNames.setFocused(false);
            callback.cancel();
        }
    }
}
