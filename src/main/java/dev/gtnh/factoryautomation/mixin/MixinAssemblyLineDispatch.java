package dev.gtnh.factoryautomation.mixin;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.gtnh.factoryautomation.assembly.AssemblyLineAccess;
import dev.gtnh.factoryautomation.assembly.AssemblyLineState;
import ggfab.mte.MTEAdvAssLine;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;
import gregtech.api.util.shutdown.ShutDownReason;
import gregtech.api.util.shutdown.SimpleShutDownReason;

/** Keeps native research, voltage/OC, maintenance, energy, pipeline timing and output checks. */
@Mixin(value = MTEAdvAssLine.class, remap = false)
public abstract class MixinAssemblyLineDispatch implements AssemblyLineAccess {

    @Unique
    private static final String factoryautomation$DISCONNECTED = "factoryautomation_assembly_disconnected";

    @Shadow
    private long inputVoltage;
    @Shadow
    private long inputEUt;
    @Unique
    private final AssemblyLineState factoryautomation$dispatch = new AssemblyLineState();

    @Override
    public AssemblyLineState factoryautomation$assemblyState() {
        return factoryautomation$dispatch;
    }

    @Unique
    private MTEAdvAssLine factoryautomation$self() {
        return (MTEAdvAssLine) (Object) this;
    }

    @Inject(method = "checkProcessing", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$validate(CallbackInfoReturnable<CheckRecipeResult> callback) {
        MTEAdvAssLine self = factoryautomation$self();
        if (factoryautomation$dispatch.managed(self) && !factoryautomation$dispatch.connected(self))
            callback.setReturnValue(CheckRecipeResultRegistry.NO_RECIPE);
    }

    @Inject(method = "checkProcessing", at = @At("RETURN"))
    private void factoryautomation$releaseProbe(CallbackInfoReturnable<CheckRecipeResult> callback) {
        MTEAdvAssLine self = factoryautomation$self();
        if (factoryautomation$dispatch.managed(self) && factoryautomation$dispatch.connected(self))
            factoryautomation$dispatch.releasePending(self);
    }

    @Inject(method = "onRunningTick", at = @At("RETURN"))
    private void factoryautomation$releaseUnused(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        MTEAdvAssLine self = factoryautomation$self();
        // Includes partial probes that cannot fill the running parallel and old saved split reservations.
        // Disconnection still preserves waiting material until its original source can be reached again.
        if (factoryautomation$dispatch.managed(self) && factoryautomation$dispatch.connected(self))
            factoryautomation$dispatch.releasePending(self);
    }

    @Inject(method = "maxParallelCalculatedByInputItems", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$itemParallel(RecipeAssemblyLine recipe, int max,
        CallbackInfoReturnable<Integer> callback) {
        MTEAdvAssLine self = factoryautomation$self();
        if (factoryautomation$dispatch.managed(self)) callback.setReturnValue(
            factoryautomation$dispatch.ensure(
                self,
                recipe,
                max,
                inputVoltage,
                inputEUt,
                ((AccessorAssemblyMultiblock) self).factoryautomation$maxBatchSize()));
    }

    @Inject(method = "maxParallelCalculatedByInputFluids", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$fluidParallel(RecipeAssemblyLine recipe, int max,
        CallbackInfoReturnable<Integer> callback) {
        MTEAdvAssLine self = factoryautomation$self();
        if (factoryautomation$dispatch.managed(self)) callback.setReturnValue(
            factoryautomation$dispatch.ensure(
                self,
                recipe,
                max,
                inputVoltage,
                inputEUt,
                ((AccessorAssemblyMultiblock) self).factoryautomation$maxBatchSize()));
    }

    @Inject(method = "getInputHatchContent", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$fluidView(int index, CallbackInfoReturnable<FluidStack> callback) {
        MTEAdvAssLine self = factoryautomation$self();
        if (factoryautomation$dispatch.managed(self))
            callback.setReturnValue(factoryautomation$dispatch.firstFluid(self, index));
    }

    @Inject(method = "drainAllFluids", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$settledFluids(RecipeAssemblyLine recipe, int parallel, CallbackInfo callback) {
        if (factoryautomation$dispatch.managed(factoryautomation$self())) callback.cancel();
    }

    @Inject(method = "onRunningTick", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$stopOffline(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        MTEAdvAssLine self = factoryautomation$self();
        factoryautomation$dispatch.track(self);
        if (factoryautomation$dispatch.managed(self) && !factoryautomation$dispatch.connected(self)) {
            boolean enabled = self.getBaseMetaTileEntity() != null && self.getBaseMetaTileEntity()
                .isAllowedToWork();
            self.stopMachine(SimpleShutDownReason.ofNormal(factoryautomation$DISCONNECTED));
            // Keep native periodic recipe checks enabled so waiting work resumes when the network returns.
            if (enabled) self.getBaseMetaTileEntity()
                .enableWorking();
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "stopMachine", at = @At("HEAD"))
    private void factoryautomation$abort(ShutDownReason reason, CallbackInfo callback) {
        MTEAdvAssLine self = factoryautomation$self();
        if (factoryautomation$dispatch.managed(self)) {
            if (factoryautomation$DISCONNECTED.equals(reason.getKey())) factoryautomation$dispatch.interrupt(self);
            else factoryautomation$dispatch.abort(self);
        }
    }

    @Inject(method = "saveNBTData", at = @At("TAIL"))
    private void factoryautomation$save(NBTTagCompound tag, CallbackInfo callback) {
        factoryautomation$dispatch.save(tag);
    }

    @Inject(method = "loadNBTData", at = @At("TAIL"))
    private void factoryautomation$load(NBTTagCompound tag, CallbackInfo callback) {
        factoryautomation$dispatch.load(tag);
        factoryautomation$dispatch.track(factoryautomation$self());
    }
}
