package dev.gtnh.aechinesenumbers.mixin;

import java.util.ArrayList;
import java.util.List;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import dev.gtnh.aechinesenumbers.TooltipTextFormat;

/** Runs before ChromaticTooltips caches and measures text; does not change component IDs or source lists. */
@Pseudo
@Mixin(targets = "com.slprime.chromatictooltips.api.TooltipLines", remap = false)
public abstract class MixinChromaticTooltipLines {

    @Shadow
    @Final
    protected List<Object> textLines;

    @ModifyVariable(
        method = "lines(Ljava/util/List;)Lcom/slprime/chromatictooltips/api/TooltipLines;",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0)
    private List<?> aechinesenumbers$lines(List<?> input) {
        if (input == null) return null;
        List<Object> result = new ArrayList<>(input.size());
        for (int i = 0; i < input.size(); i++) {
            Object line = input.get(i);
            result.add(
                line instanceof String && (i > 0 || !textLines.isEmpty()) ? TooltipTextFormat.formatLine((String) line)
                    : line);
        }
        return result;
    }

    @ModifyVariable(
        method = "line(Ljava/lang/String;)Lcom/slprime/chromatictooltips/api/TooltipLines;",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0)
    private String aechinesenumbers$line(String line) {
        return textLines.isEmpty() ? line : TooltipTextFormat.formatLine(line);
    }
}
