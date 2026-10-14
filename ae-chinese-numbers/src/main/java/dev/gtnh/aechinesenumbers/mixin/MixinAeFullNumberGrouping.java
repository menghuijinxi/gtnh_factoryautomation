package dev.gtnh.aechinesenumbers.mixin;

import java.text.NumberFormat;
import java.util.Locale;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

import dev.gtnh.aechinesenumbers.ChineseTooltipFormat;

@Pseudo
@Mixin(
    targets = { "appeng.client.gui.widgets.GuiCraftingCPUTable", "appeng.client.gui.implementations.GuiAmount",
        "appeng.client.gui.implementations.GuiCraftingCPU", "appeng.client.gui.implementations.GuiCraftConfirm",
        "appeng.client.gui.implementations.GuiMEMonitorable", "appeng.client.gui.implementations.GuiOptimizePatterns",
        "appeng.client.gui.implementations.GuiNetworkStatus", "appeng.items.misc.ItemEncodedPattern",
        "appeng.items.AEBaseCell", "appeng.items.AEBasePortableCell", "appeng.items.tools.powered.ToolMassCannon",
        "appeng.items.tools.powered.powersink.AERootPoweredItem", "appeng.block.AEBaseItemBlockChargeable",
        "appeng.container.implementations.CraftingCPUStatus", "appeng.util.RoundHelper" },
    remap = false)
public abstract class MixinAeFullNumberGrouping {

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
        at = @At(
            value = "INVOKE",
            target = "Ljava/text/NumberFormat;getInstance(Ljava/util/Locale;)Ljava/text/NumberFormat;"),
        require = 0)
    private static NumberFormat aechinesenumbers$localizedInstance(Locale locale) {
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

    @Group(name = "fullNumberGrouping", min = 1)
    @Redirect(
        method = "*",
        at = @At(
            value = "INVOKE",
            target = "Ljava/text/NumberFormat;getNumberInstance(Ljava/util/Locale;)Ljava/text/NumberFormat;"),
        require = 0)
    private static NumberFormat aechinesenumbers$localizedNumberInstance(Locale locale) {
        return ChineseTooltipFormat.create();
    }
}
