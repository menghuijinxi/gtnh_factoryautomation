package dev.gtnh.aechinesenumbers.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import dev.gtnh.aechinesenumbers.ChineseTooltipFormat;

@Pseudo
@Mixin(
    targets = { "com.glodblock.github.inventory.gui.TankMouseHandler",
        "com.glodblock.github.client.gui.GuiFluidPatternEncoder", "com.glodblock.github.common.item.ItemFluidPacket" },
    remap = false)
public abstract class MixinAe2FcCommaNumberGrouping {

    @Redirect(
        method = "*",
        at = @At(
            value = "INVOKE",
            target = "Ljava/lang/String;format(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"))
    private static String aechinesenumbers$groupCommaIntegers(String pattern, Object[] arguments) {
        return ChineseTooltipFormat.formatCommaIntegers(pattern, arguments);
    }
}
