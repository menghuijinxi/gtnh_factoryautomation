package dev.gtnh.aechinesenumbers.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.gtnh.aechinesenumbers.ChineseNumberFormat;
import gregtech.api.util.GTUtility;

@Mixin(value = GTUtility.class, remap = false)
public abstract class MixinGregTechNumbers {

    @Inject(method = "formatShortenedLong(J)Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private static void aechinesenumbers$compact(long number, CallbackInfoReturnable<String> callback) {
        callback.setReturnValue(ChineseNumberFormat.format(number));
    }
}
