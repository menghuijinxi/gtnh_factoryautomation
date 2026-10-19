package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.core.sync.GuiBridge;
import dev.gtnh.factoryautomation.ae.terminal.PartFactoryTerminal;

/** Resolve every GUI at the real mounted side, so multiple factory parts can coexist on one cable bus. */
@Mixin(value = GuiBridge.class, remap = false)
public abstract class MixinFactoryTerminalBridge {

    @Shadow
    private Class tileClass;

    @Inject(method = "CorrectTileOrPart", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$accept(Object host, CallbackInfoReturnable<Boolean> callback) {
        if (host instanceof PartFactoryTerminal part && tileClass != null)
            callback.setReturnValue(tileClass.isInstance(part.guiHost((GuiBridge) (Object) this)));
    }

    @ModifyVariable(method = { "ConstructContainer", "ConstructGui" }, at = @At("HEAD"), argsOnly = true, index = 3)
    private Object factoryautomation$host(Object host) {
        return host instanceof PartFactoryTerminal part ? part.guiHost((GuiBridge) (Object) this) : host;
    }
}
