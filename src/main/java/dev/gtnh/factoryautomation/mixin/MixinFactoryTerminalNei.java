package dev.gtnh.factoryautomation.mixin;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.recipe.TemplateRecipeHandler;
import dev.gtnh.factoryautomation.ae.terminal.TerminalContainer;
import dev.gtnh.factoryautomation.client.TerminalNei;

@Mixin(value = TemplateRecipeHandler.class, remap = false)
public abstract class MixinFactoryTerminalNei {

    @Inject(method = "hasOverlay", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$overlay(GuiContainer gui, Container inventory, int index,
        CallbackInfoReturnable<Boolean> callback) {
        if (TerminalNei.supports(gui, this)) callback.setReturnValue(true);
    }

    @Inject(method = "getOverlayHandler", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$handler(GuiContainer gui, int index,
        CallbackInfoReturnable<IOverlayHandler> callback) {
        if (TerminalNei.supports(gui, this)) callback.setReturnValue(new TerminalNei());
    }

    @Inject(method = "getOverlayHandler", at = @At("RETURN"), cancellable = true)
    private void factoryautomation$otherRecipe(GuiContainer gui, int index,
        CallbackInfoReturnable<IOverlayHandler> callback) {
        IOverlayHandler original = callback.getReturnValue();
        if (original != null && !(original instanceof TerminalNei)
            && gui.inventorySlots instanceof appeng.container.implementations.ContainerPatternTerm
            && gui.inventorySlots instanceof TerminalContainer terminal
            && terminal.factoryautomation$terminal() != null)
            callback.setReturnValue((screen, handler, recipe, shift) -> {
                terminal.factoryautomation$terminal()
                    .send("clearReference");
                original.overlayRecipe(screen, handler, recipe, shift);
            });
    }
}
