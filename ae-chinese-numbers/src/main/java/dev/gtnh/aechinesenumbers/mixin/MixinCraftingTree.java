package dev.gtnh.aechinesenumbers.mixin;

import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.api.config.TerminalFontSize;
import appeng.client.gui.AEBaseGui;
import appeng.client.gui.widgets.GuiCraftingTree;
import dev.gtnh.aechinesenumbers.ChineseNumberFormat;
import dev.gtnh.aechinesenumbers.client.SlotNumberRenderer;

@Mixin(value = GuiCraftingTree.class, remap = false)
public abstract class MixinCraftingTree {

    @Shadow
    @Final
    private AEBaseGui parent;

    @Inject(method = "drawSmallStackCount(IILjava/lang/String;I)V", at = @At("HEAD"), cancellable = true)
    private void aechinesenumbers$fit(int x, int y, String text, int color, CallbackInfo callback) {
        if (ChineseNumberFormat.hasChineseUnit(text)) {
            GL11.glPushMatrix();
            try {
                GL11.glTranslatef(0, 0, 100);
                SlotNumberRenderer
                    .draw(x, y, text, parent.getFontRenderer(), TerminalFontSize.SMALL, color, false, true);
            } finally {
                GL11.glPopMatrix();
            }
            callback.cancel();
        }
    }
}
