package dev.gtnh.aechinesenumbers.mixin;

import java.util.List;

import net.minecraft.client.gui.GuiScreen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import dev.gtnh.aechinesenumbers.TooltipTextFormat;

@Mixin(value = GuiScreen.class, remap = false)
public abstract class MixinVanillaTooltip {

    @ModifyVariable(
        method = "drawHoveringText(Ljava/util/List;IILnet/minecraft/client/gui/FontRenderer;)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0)
    private List<String> aechinesenumbers$tooltip(List<String> lines) {
        return TooltipTextFormat.formatLines(lines);
    }
}
