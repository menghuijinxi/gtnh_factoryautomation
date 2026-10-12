package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.client.gui.implementations.GuiCellWorkbench;
import dev.gtnh.factoryautomation.client.CategoryCardGui;

@Mixin(value = GuiCellWorkbench.class, remap = false)
public abstract class MixinGuiCellWorkbench {

    @Inject(method = "handleButtonVisibility", at = @At("RETURN"))
    private void factoryautomation$hideRegexButton(CallbackInfo callback) {
        ((CategoryCardGui) this).factoryautomation$hideCategoryRegex();
    }
}
