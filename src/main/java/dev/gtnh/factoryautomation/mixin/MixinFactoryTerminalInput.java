package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.client.gui.implementations.GuiInterfaceTerminal;
import appeng.client.gui.implementations.GuiMEMonitorable;
import dev.gtnh.factoryautomation.client.TerminalPanel;
import dev.gtnh.factoryautomation.client.TerminalScreen;

@Mixin(value = { GuiMEMonitorable.class, GuiInterfaceTerminal.class }, remap = false)
public abstract class MixinFactoryTerminalInput {

    @Inject(method = "keyTyped", at = @At("HEAD"), cancellable = true, remap = true)
    private void factoryautomation$key(char typed, int key, CallbackInfo callback) {
        TerminalPanel panel = ((TerminalScreen) this).factoryautomation$panel();
        if (panel != null && panel.key(typed, key)) callback.cancel();
    }
}
