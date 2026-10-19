package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.container.implementations.ContainerPatternTerm;
import appeng.util.Platform;
import dev.gtnh.factoryautomation.ae.terminal.TerminalContainer;

@Mixin(value = ContainerPatternTerm.class, remap = false)
public abstract class MixinFactoryTerminalPattern {

    @Inject(method = "clear", at = @At("RETURN"))
    private void factoryautomation$clear(CallbackInfo callback) {
        if (Platform.isServer() && ((TerminalContainer) this).factoryautomation$terminal() != null)
            ((TerminalContainer) this).factoryautomation$terminal()
                .clearReference();
    }
}
