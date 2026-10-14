package dev.gtnh.aechinesenumbers.mixin;

import java.math.BigDecimal;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.cleanroommc.modularui.utils.NumberFormat;

import dev.gtnh.aechinesenumbers.ChineseNumberFormat;
import dev.gtnh.aechinesenumbers.ChineseTooltipFormat;

@Mixin(value = NumberFormat.class, remap = false)
public abstract class MixinModularNumbers {

    @Inject(
        method = "format(DLcom/cleanroommc/modularui/utils/NumberFormat$Params;)Ljava/lang/String;",
        at = @At("HEAD"),
        cancellable = true)
    private static void aechinesenumbers$amount(double amount, NumberFormat.Params params,
        CallbackInfoReturnable<String> callback) {
        if (params == NumberFormat.AMOUNT_TEXT && Math.abs(amount) >= 1000 && Double.isFinite(amount)) {
            callback.setReturnValue(ChineseNumberFormat.format(Double.valueOf(amount)));
        } else if (params != NumberFormat.AMOUNT_TEXT && Double.isFinite(amount)) {
            callback.setReturnValue(ChineseTooltipFormat.regroup(params.format.format(amount)));
        }
    }

    @Inject(
        method = "format(Ljava/math/BigDecimal;Lcom/cleanroommc/modularui/utils/NumberFormat$Params;)Ljava/lang/String;",
        at = @At("HEAD"),
        cancellable = true)
    private static void aechinesenumbers$decimal(BigDecimal amount, NumberFormat.Params params,
        CallbackInfoReturnable<String> callback) {
        if (params == NumberFormat.AMOUNT_TEXT && amount.abs()
            .compareTo(BigDecimal.valueOf(1000)) >= 0) {
            callback.setReturnValue(ChineseNumberFormat.format(amount));
        } else if (params != NumberFormat.AMOUNT_TEXT) {
            callback.setReturnValue(ChineseTooltipFormat.regroup(params.format.format(amount)));
        }
    }
}
