package dev.gtnh.aechinesenumbers.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
import com.gtnewhorizon.gtnhlib.util.numberformatting.options.CompactOptions;
import com.gtnewhorizon.gtnhlib.util.numberformatting.options.FormatOptions;

import dev.gtnh.aechinesenumbers.ChineseNumberFormat;
import dev.gtnh.aechinesenumbers.ChineseTooltipFormat;

@Mixin(value = NumberFormatUtil.class, remap = false)
public abstract class MixinLibraryNumbers {

    @Inject(
        method = "formatNumber(Ljava/lang/Number;Lcom/gtnewhorizon/gtnhlib/util/numberformatting/options/FormatOptions;)Ljava/lang/String;",
        at = @At("RETURN"),
        cancellable = true)
    private static void aechinesenumbers$full(Number number, FormatOptions options,
        CallbackInfoReturnable<String> callback) {
        String result = callback.getReturnValue();
        callback.setReturnValue(
            result.indexOf('E') >= 0 || result.indexOf('e') >= 0 ? ChineseTooltipFormat.format(number)
                : ChineseTooltipFormat.regroup(result));
    }

    @Inject(
        method = "formatNumberCompact(Ljava/lang/Number;Lcom/gtnewhorizon/gtnhlib/util/numberformatting/options/CompactOptions;)Ljava/lang/String;",
        at = @At("HEAD"),
        cancellable = true)
    private static void aechinesenumbers$compact(Number number, CompactOptions options,
        CallbackInfoReturnable<String> callback) {
        if (Math.abs(number.doubleValue()) >= 1000 && Double.isFinite(number.doubleValue())) {
            callback.setReturnValue(ChineseNumberFormat.format(number));
        }
    }
}
