package dev.gtnh.aechinesenumbers.mixin;

import java.text.NumberFormat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import dev.gtnh.aechinesenumbers.ChineseTooltipFormat;

@Pseudo
@Mixin(targets = "appeng.integration.modules.waila.part.IOBusWailaDataProvider", remap = false)
public abstract class MixinAeWailaNumberGrouping {

    @Redirect(
        method = "*",
        at = @At(value = "INVOKE", target = "Ljava/text/NumberFormat;getInstance()Ljava/text/NumberFormat;"))
    private static NumberFormat aechinesenumbers$instance() {
        return ChineseTooltipFormat.create();
    }
}
