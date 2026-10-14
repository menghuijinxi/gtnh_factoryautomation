package dev.gtnh.aechinesenumbers.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.utils.Alignment;

import dev.gtnh.aechinesenumbers.ChineseNumberFormat;
import dev.gtnh.aechinesenumbers.client.CommonSlotNumberRenderer;

@Mixin(value = GuiDraw.class, remap = false)
public abstract class MixinModularItemAmounts {

    @Inject(
        method = "drawAmountText(ILjava/lang/String;IIIILcom/cleanroommc/modularui/utils/Alignment;)V",
        at = @At("HEAD"),
        cancellable = true)
    private static void aechinesenumbers$integer(int amount, String prefix, int x, int y, int width, int height,
        Alignment alignment, CallbackInfo callback) {
        if (amount >= 1000 && alignment == Alignment.BottomRight) {
            CommonSlotNumberRenderer
                .draw((prefix == null ? "" : prefix) + ChineseNumberFormat.format(amount), x, y, width, height);
            callback.cancel();
        }
    }

    @Inject(
        method = "drawAmountText(JLjava/lang/String;IIIILcom/cleanroommc/modularui/utils/Alignment;)V",
        at = @At("HEAD"),
        cancellable = true)
    private static void aechinesenumbers$long(long amount, String prefix, int x, int y, int width, int height,
        Alignment alignment, CallbackInfo callback) {
        if (amount >= 1000 && alignment == Alignment.BottomRight) {
            CommonSlotNumberRenderer
                .draw((prefix == null ? "" : prefix) + ChineseNumberFormat.format(amount), x, y, width, height);
            callback.cancel();
        }
    }
}
