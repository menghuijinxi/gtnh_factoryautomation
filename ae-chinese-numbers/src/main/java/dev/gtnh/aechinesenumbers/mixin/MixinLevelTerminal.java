package dev.gtnh.aechinesenumbers.mixin;

import net.minecraft.client.gui.FontRenderer;

import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.api.config.TerminalFontSize;
import appeng.core.AEConfig;
import dev.gtnh.aechinesenumbers.ChineseNumberFormat;
import dev.gtnh.aechinesenumbers.client.SlotNumberRenderer;

@Pseudo
@Mixin(targets = "com.glodblock.github.client.gui.GuiLevelTerminal", remap = false)
public abstract class MixinLevelTerminal {

    @Inject(method = "drawReadableAmount", at = @At("HEAD"), cancellable = true)
    private void aechinesenumbers$fit(FontRenderer font, long amount, boolean alignBottom, int color,
        CallbackInfo callback) {
        String text = ChineseNumberFormat.format(amount);
        if (ChineseNumberFormat.hasChineseUnit(text)) {
            GL11.glDisable(GL11.GL_LIGHTING);
            try {
                SlotNumberRenderer.draw(
                    0,
                    0,
                    text,
                    font,
                    AEConfig.instance.getTerminalFontSize() == TerminalFontSize.SMALL,
                    color,
                    true,
                    alignBottom);
            } finally {
                GL11.glEnable(GL11.GL_LIGHTING);
            }
            callback.cancel();
        }
    }
}
