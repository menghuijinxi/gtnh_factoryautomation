package dev.gtnh.aechinesenumbers.mixin;

import net.minecraft.client.gui.FontRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.api.config.TerminalFontSize;
import appeng.client.render.StackSizeRenderer;
import dev.gtnh.aechinesenumbers.ChineseNumberFormat;
import dev.gtnh.aechinesenumbers.client.SlotNumberRenderer;

@Mixin(value = StackSizeRenderer.class, remap = false)
public abstract class MixinStackSizeRenderer {

    @Inject(
        method = "drawStackSize(IILjava/lang/String;Lnet/minecraft/client/gui/FontRenderer;Lappeng/api/config/TerminalFontSize;)V",
        at = @At("HEAD"),
        cancellable = true)
    private static void aechinesenumbers$fit(int x, int y, String text, FontRenderer font, TerminalFontSize fontSize,
        CallbackInfo callback) {
        if (ChineseNumberFormat.hasChineseUnit(text)) {
            SlotNumberRenderer.draw(x, y, text, font, fontSize == TerminalFontSize.SMALL, 0xFFFFFF, false, true);
            callback.cancel();
        }
    }
}
