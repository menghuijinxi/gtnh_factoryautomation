package dev.gtnh.aechinesenumbers.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.cleanroommc.modularui.drawable.text.RichText;

import dev.gtnh.aechinesenumbers.TooltipTextFormat;
import dev.gtnh.aechinesenumbers.client.TooltipContent;

@Mixin(value = RichText.class, remap = false)
public abstract class MixinModularTooltipContent implements TooltipContent {

    @Unique
    private boolean aechinesenumbers$tooltip;
    @Unique
    private boolean aechinesenumbers$title = true;

    @Override
    public void aechinesenumbers$markTooltip() {
        aechinesenumbers$tooltip = true;
    }

    @Inject(method = "reset()Lcom/cleanroommc/modularui/drawable/text/RichText;", at = @At("HEAD"))
    private void aechinesenumbers$reset(CallbackInfoReturnable<RichText> callback) {
        aechinesenumbers$title = true;
    }

    @ModifyVariable(
        method = "add(Ljava/lang/String;)Lcom/cleanroommc/modularui/drawable/text/RichText;",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0)
    private String aechinesenumbers$content(String value) {
        if (!aechinesenumbers$tooltip) return value;
        if (aechinesenumbers$title) {
            aechinesenumbers$title = false;
            return value;
        }
        return TooltipTextFormat.formatLine(value);
    }
}
