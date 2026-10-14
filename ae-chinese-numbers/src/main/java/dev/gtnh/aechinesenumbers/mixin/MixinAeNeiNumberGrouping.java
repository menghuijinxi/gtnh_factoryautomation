package dev.gtnh.aechinesenumbers.mixin;

import java.text.NumberFormat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

import dev.gtnh.aechinesenumbers.ChineseTooltipFormat;

@Pseudo
@Mixin(
    targets = { "appeng.integration.modules.NEIHelpers.NEICellViewHandler",
        "appeng.integration.modules.NEIHelpers.NEIPatternViewHandler" },
    remap = false)
public abstract class MixinAeNeiNumberGrouping {

    @Group(name = "fullNumberGrouping", min = 1)
    @Redirect(
        method = "*",
        at = @At(value = "INVOKE", target = "Ljava/text/NumberFormat;getInstance()Ljava/text/NumberFormat;"),
        require = 0)
    private static NumberFormat aechinesenumbers$instance() {
        return ChineseTooltipFormat.create();
    }

    @Group(name = "fullNumberGrouping", min = 1)
    @Redirect(
        method = "*",
        at = @At(value = "INVOKE", target = "Ljava/text/NumberFormat;getNumberInstance()Ljava/text/NumberFormat;"),
        require = 0)
    private static NumberFormat aechinesenumbers$numberInstance() {
        return ChineseTooltipFormat.create();
    }
}
