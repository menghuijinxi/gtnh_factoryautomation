package dev.gtnh.factoryautomation.mixin;

import net.minecraft.client.gui.inventory.GuiContainer;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.RecipeHandlerRef;
import dev.gtnh.factoryautomation.client.TerminalCraftingNei;
import dev.gtnh.factoryautomation.client.TerminalNei;

/** Resolve the same factory transfer for NEI's actual plus-button validation and execution. */
@Mixin(value = RecipeHandlerRef.class, remap = false)
public abstract class MixinFactoryTerminalRecipeTransfer {

    @Shadow
    @Final
    public IRecipeHandler handler;

    @Inject(method = "getOverlayHandler", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$transfer(GuiContainer gui, CallbackInfoReturnable<IOverlayHandler> callback) {
        GuiContainer target = gui instanceof GuiRecipe<?>recipe ? recipe.firstGui : gui;
        if (target != null && TerminalNei.supports(target, handler)) callback.setReturnValue(new TerminalNei());
        else if (target != null && TerminalCraftingNei.supports(target, handler))
            callback.setReturnValue(new TerminalCraftingNei());
    }
}
