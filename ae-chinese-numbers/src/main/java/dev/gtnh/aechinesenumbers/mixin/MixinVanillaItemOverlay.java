package dev.gtnh.aechinesenumbers.mixin;

import java.math.BigInteger;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.entity.RenderItem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

import dev.gtnh.aechinesenumbers.ChineseNumberFormat;
import dev.gtnh.aechinesenumbers.client.SlotNumberRenderer;

@Mixin(value = RenderItem.class, remap = false)
public abstract class MixinVanillaItemOverlay {

    // Explicit MCP/SRG aliases keep this separate artifact independent of the main mod's refmap.
    @Group(name = "itemAmount", min = 1)
    @Redirect(
        method = { "renderItemOverlayIntoGUI", "func_94148_a" },
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/FontRenderer;func_78261_a(Ljava/lang/String;III)I"),
        require = 0)
    private int aechinesenumbers$srgAmount(FontRenderer font, String text, int x, int y, int color) {
        return aechinesenumbers$draw(font, text, x, y, color);
    }

    @Group(name = "itemAmount", min = 1)
    @Redirect(
        method = { "renderItemOverlayIntoGUI", "func_94148_a" },
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/FontRenderer;drawStringWithShadow(Ljava/lang/String;III)I"),
        require = 0)
    private int aechinesenumbers$mcpAmount(FontRenderer font, String text, int x, int y, int color) {
        return aechinesenumbers$draw(font, text, x, y, color);
    }

    private int aechinesenumbers$draw(FontRenderer font, String text, int x, int y, int color) {
        if (text != null && text.matches("[0-9]{4,}")) {
            BigInteger amount = new BigInteger(text);
            SlotNumberRenderer.draw(
                x + font.getStringWidth(text) - 17,
                y - 9,
                ChineseNumberFormat.format(amount),
                font,
                false,
                color,
                false,
                true);
            return x + font.getStringWidth(text);
        }
        return font.drawStringWithShadow(text, x, y, color);
    }
}
