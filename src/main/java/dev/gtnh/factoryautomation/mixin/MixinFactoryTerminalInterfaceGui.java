package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.client.gui.implementations.GuiInterfaceTerminal;
import appeng.client.gui.widgets.MEGuiTextField;
import dev.gtnh.factoryautomation.client.TerminalPanel;
import dev.gtnh.factoryautomation.client.TerminalScreen;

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
