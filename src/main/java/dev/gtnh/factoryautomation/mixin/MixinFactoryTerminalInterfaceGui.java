package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.client.gui.implementations.GuiInterfaceTerminal;
import dev.gtnh.factoryautomation.client.TerminalPanel;
import dev.gtnh.factoryautomation.client.TerminalScreen;

@Mixin(value = GuiInterfaceTerminal.class, remap = false)
public abstract class MixinFactoryTerminalInterfaceGui {

    @Inject(method = "handleMouseInput", at = @At("HEAD"), cancellable = true, remap = true)
    private void factoryautomation$mouse(CallbackInfo callback) {
        TerminalPanel panel = ((TerminalScreen) this).factoryautomation$panel();
        if (panel != null && panel.mouse()) callback.cancel();
    }
}
