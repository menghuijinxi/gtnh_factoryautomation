package dev.gtnh.aechinesenumbers.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.gtnewhorizons.modularui.api.drawable.GuiHelper;

import dev.gtnh.aechinesenumbers.TooltipTextFormat;

@Mixin(value = GuiHelper.class, remap = false)
public abstract class MixinLegacyModularTooltip {

    @ModifyVariable(
        method = "drawHoveringTextFormatted(Ljava/util/List;Ljava/util/List;Lcom/gtnewhorizons/modularui/api/math/Pos2d;Lcom/gtnewhorizons/modularui/api/math/Size;IFZLcom/gtnewhorizons/modularui/api/math/Alignment;Z)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0)
    private static List<String> aechinesenumbers$tooltip(List<String> lines) {
        return TooltipTextFormat.formatLines(lines);
    }
}
