package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.client.gui.implementations.GuiPatternTerm;
import appeng.client.gui.implementations.GuiPatternTermEx;
import dev.gtnh.factoryautomation.client.TerminalPanel;
import dev.gtnh.factoryautomation.client.TerminalScreen;

@Mixin(value = { GuiPatternTerm.class, GuiPatternTermEx.class }, remap = false)
public abstract class MixinFactoryTerminalRecipeSlots {

    @Inject(method = { "getInputSlotOffsetY", "getOutputSlotOffsetY" }, at = @At("RETURN"), cancellable = true)
    private void factoryautomation$offset(CallbackInfoReturnable<Integer> callback) {
        if (((TerminalScreen) this).factoryautomation$panel() != null)
            callback.setReturnValue(callback.getReturnValue() + TerminalPanel.RECIPE_HEIGHT);
    }
}
