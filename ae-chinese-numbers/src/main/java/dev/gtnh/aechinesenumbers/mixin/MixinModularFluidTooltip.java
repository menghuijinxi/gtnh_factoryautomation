package dev.gtnh.aechinesenumbers.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.cleanroommc.modularui.widgets.slot.FluidSlot;

import dev.gtnh.aechinesenumbers.ChineseTooltipFormat;

@Mixin(value = FluidSlot.class, remap = false)
public abstract class MixinModularFluidTooltip {

    @Inject(method = "formatFluidTooltipAmount", at = @At("RETURN"), cancellable = true)
    private void aechinesenumbers$amount(double amount, CallbackInfoReturnable<String> callback) {
        callback.setReturnValue(ChineseTooltipFormat.regroup(callback.getReturnValue()));
    }
}
