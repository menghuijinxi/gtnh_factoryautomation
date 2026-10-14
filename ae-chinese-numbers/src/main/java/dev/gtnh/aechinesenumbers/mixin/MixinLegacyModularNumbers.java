package dev.gtnh.aechinesenumbers.mixin;

import java.text.DecimalFormat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnewhorizons.modularui.api.NumberFormatMUI;

import dev.gtnh.aechinesenumbers.ChineseNumberFormat;
import dev.gtnh.aechinesenumbers.ChineseTooltipFormat;

@Mixin(value = NumberFormatMUI.class, remap = false)
public abstract class MixinLegacyModularNumbers {

    @Redirect(
        method = "format*",
        at = @At(
            value = "INVOKE",
            target = "Ljava/text/DecimalFormat;format(DLjava/lang/StringBuffer;Ljava/text/FieldPosition;)Ljava/lang/StringBuffer;"))
    private StringBuffer aechinesenumbers$double(DecimalFormat format, double number, StringBuffer output,
        java.text.FieldPosition position) {
        return output.append(ChineseTooltipFormat.regroup(format.format(number)));
    }

    @Redirect(
        method = "format*",
        at = @At(
            value = "INVOKE",
            target = "Ljava/text/DecimalFormat;format(JLjava/lang/StringBuffer;Ljava/text/FieldPosition;)Ljava/lang/StringBuffer;"))
    private StringBuffer aechinesenumbers$long(DecimalFormat format, long number, StringBuffer output,
        java.text.FieldPosition position) {
        return output.append(ChineseTooltipFormat.regroup(format.format(number)));
    }

    @Redirect(
        method = "format*",
        at = @At(
            value = "INVOKE",
            target = "Ljava/text/DecimalFormat;format(Ljava/lang/Object;Ljava/lang/StringBuffer;Ljava/text/FieldPosition;)Ljava/lang/StringBuffer;"))
    private StringBuffer aechinesenumbers$object(DecimalFormat format, Object number, StringBuffer output,
        java.text.FieldPosition position) {
        return output.append(ChineseTooltipFormat.regroup(format.format(number)));
    }

    @Inject(
        method = "formatWithSuffix(JLjava/lang/StringBuffer;)Ljava/lang/StringBuffer;",
        at = @At("HEAD"),
        cancellable = true)
    private void aechinesenumbers$compact(long number, StringBuffer output,
        CallbackInfoReturnable<StringBuffer> callback) {
        callback.setReturnValue(output.append(ChineseNumberFormat.format(number)));
    }
}
