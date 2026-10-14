package dev.gtnh.aechinesenumbers.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.cleanroommc.modularui.drawable.text.RichText;
import com.cleanroommc.modularui.screen.RichTooltip;

import dev.gtnh.aechinesenumbers.client.TooltipContent;

@Mixin(value = RichTooltip.class, remap = false)
public abstract class MixinModularRichTooltip {

    @Shadow
    @Final
    private RichText text;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void aechinesenumbers$mark(CallbackInfo callback) {
        ((TooltipContent) text).aechinesenumbers$markTooltip();
    }
}
