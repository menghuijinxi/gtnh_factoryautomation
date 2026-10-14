package dev.gtnh.aechinesenumbers.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.util.ReadableNumberConverter;
import dev.gtnh.aechinesenumbers.ChineseNumberFormat;

@Mixin(value = ReadableNumberConverter.class, remap = false)
public abstract class MixinReadableNumberConverter {

    @Inject(
        method = { "toSlimReadableForm(J)Ljava/lang/String;", "toWideReadableForm(J)Ljava/lang/String;" },
        at = @At("HEAD"),
        cancellable = true,
        require = 2)
    private void aechinesenumbers$format(long number, CallbackInfoReturnable<String> callback) {
        callback.setReturnValue(ChineseNumberFormat.format(number));
    }
}
