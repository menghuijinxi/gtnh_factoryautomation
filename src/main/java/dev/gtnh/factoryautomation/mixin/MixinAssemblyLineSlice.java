package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.gtnh.factoryautomation.assembly.AssemblyLineAccess;
import dev.gtnh.factoryautomation.assembly.AssemblyLineState;
import ggfab.mte.MTEAdvAssLine;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;

@Mixin(targets = "ggfab.mte.MTEAdvAssLine$Slice", remap = false)
public abstract class MixinAssemblyLineSlice {

    @Shadow
    @Final
    private int id;
    @Shadow
    private int progress;
    @Shadow
    @Final
    private MTEAdvAssLine this$0;

    @Inject(method = "start", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$consume(CallbackInfoReturnable<Boolean> callback) {
        AssemblyLineState state = ((AssemblyLineAccess) this$0).factoryautomation$assemblyState();
        if (!state.managed(this$0)) return;
        AccessorAssemblyLine access = (AccessorAssemblyLine) this$0;
        RecipeAssemblyLine recipe = access.factoryautomation$currentRecipe();
        if (progress >= 0 || recipe == null
            || !state.consume(this$0, recipe, access.factoryautomation$currentParallel(), id)) {
            callback.setReturnValue(false);
            return;
        }
        progress = this$0.mMaxProgresstime / recipe.mInputs.length;
        callback.setReturnValue(true);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void factoryautomation$finished(CallbackInfo callback) {
        AssemblyLineState state = ((AssemblyLineAccess) this$0).factoryautomation$assemblyState();
        if (!state.managed(this$0)) return;
        RecipeAssemblyLine recipe = ((AccessorAssemblyLine) this$0).factoryautomation$currentRecipe();
        if (recipe != null && id + 1 == recipe.mInputs.length && progress < 0) state.complete(this$0, id);
    }
}
