package dev.gtnh.factoryautomation.mixin;

import java.util.ArrayList;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.gtnh.factoryautomation.assembly.AssemblyLedger;
import dev.gtnh.factoryautomation.assembly.AssemblyLineAccess;
import dev.gtnh.factoryautomation.assembly.AssemblyLineState;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;
import gregtech.api.util.GTUtility;
import gregtech.api.util.OverclockCalculator;
import gregtech.api.util.shutdown.SimpleShutDownReason;
import gregtech.common.tileentities.machines.multi.MTEAssemblyLine;

/** Only substitutes material ownership; research, OC, batch sizing, power and output checks stay native. */
@Mixin(value = MTEAssemblyLine.class, remap = false)
public abstract class MixinStandardAssemblyLineDispatch implements AssemblyLineAccess {

    @Unique
    private final AssemblyLineState factoryautomation$dispatch = new AssemblyLineState();
    @Unique
    private RecipeAssemblyLine factoryautomation$recipe;
    @Unique
    private int factoryautomation$maximum;
    @Unique
    private boolean factoryautomation$committed;

    @Override
    public AssemblyLineState factoryautomation$assemblyState() {
        return factoryautomation$dispatch;
    }

    @Unique
    private MTEAssemblyLine factoryautomation$self() {
        return (MTEAssemblyLine) (Object) this;
    }

    @Inject(method = "checkProcessing", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$validate(CallbackInfoReturnable<CheckRecipeResult> callback) {
        factoryautomation$recipe = null;
        factoryautomation$committed = false;
        MTEAssemblyLine self = factoryautomation$self();
        if (factoryautomation$dispatch.managed(self) && !factoryautomation$dispatch.connected(self))
            callback.setReturnValue(CheckRecipeResultRegistry.NO_RECIPE);
    }

    @Redirect(
        method = "checkProcessing",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/util/OverclockCalculator;calculateMultiplierUnderOneTick()D"))
    private double factoryautomation$nativeLimit(OverclockCalculator calculator) {
        double multiplier = calculator.calculateMultiplierUnderOneTick();
        factoryautomation$maximum = GTUtility.safeInt((long) multiplier, 0);
        MTEAssemblyLine self = factoryautomation$self();
        if (self.isBatchModeEnabled()) factoryautomation$maximum = GTUtility.safeInt(
            (long) factoryautomation$maximum * ((AccessorAssemblyMultiblock) self).factoryautomation$maxBatchSize(),
            0);
        return multiplier;
    }

    @Redirect(
        method = "checkProcessing",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/util/GTRecipe$RecipeAssemblyLine;getItemConsumptionAmountArray(Ljava/util/ArrayList;Lgregtech/api/util/GTRecipe$RecipeAssemblyLine;)[I"))
    private int[] factoryautomation$reserve(ArrayList<MTEHatchInputBus> buses, RecipeAssemblyLine recipe) {
        MTEAssemblyLine self = factoryautomation$self();
        if (!factoryautomation$dispatch.managed(self))
            return RecipeAssemblyLine.getItemConsumptionAmountArray(buses, recipe);
        factoryautomation$recipe = recipe;
        if (factoryautomation$dispatch.ensureBatch(self, recipe, factoryautomation$maximum) <= 0) return null;
        AssemblyLedger.Ticket ticket = factoryautomation$dispatch.pending();
        int[] amounts = new int[ticket.length()];
        for (int i = 0; i < amounts.length; i++) amounts[i] = ticket.item(i).stackSize / ticket.parallel;
        return amounts;
    }

    @Redirect(
        method = "checkProcessing",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/util/GTRecipe$RecipeAssemblyLine;maxParallelCalculatedByInputItems(Ljava/util/ArrayList;I[ILjava/util/Map;)D"))
    private double factoryautomation$itemParallel(ArrayList<MTEHatchInputBus> buses, int max, int[] amounts,
        Map<GTUtility.ItemId, ItemStack> stored) {
        if (!factoryautomation$dispatch.managed(factoryautomation$self()))
            return RecipeAssemblyLine.maxParallelCalculatedByInputItems(buses, max, amounts, stored);
        AssemblyLedger.Ticket ticket = factoryautomation$dispatch.pending();
        return ticket == null ? 0 : Math.min(max, ticket.parallel);
    }

    @Redirect(
        method = "checkProcessing",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/util/GTRecipe$RecipeAssemblyLine;maxParallelCalculatedByInputFluids(Ljava/util/ArrayList;I[Lnet/minecraftforge/fluids/FluidStack;Ljava/util/Map;)D"))
    private double factoryautomation$fluidParallel(ArrayList<MTEHatchInput> hatches, int max, FluidStack[] amounts,
        Map<Fluid, FluidStack> stored) {
        if (!factoryautomation$dispatch.managed(factoryautomation$self()))
            return RecipeAssemblyLine.maxParallelCalculatedByInputFluids(hatches, max, amounts, stored);
        AssemblyLedger.Ticket ticket = factoryautomation$dispatch.pending();
        return ticket == null ? 0 : Math.min(max, ticket.parallel);
    }

    @Redirect(
        method = "checkProcessing",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/util/GTRecipe$RecipeAssemblyLine;consumeInputItems(Ljava/util/ArrayList;I[ILjava/util/Map;)V"))
    private void factoryautomation$consume(ArrayList<MTEHatchInputBus> buses, int parallel, int[] amounts,
        Map<GTUtility.ItemId, ItemStack> stored) {
        MTEAssemblyLine self = factoryautomation$self();
        if (!factoryautomation$dispatch.managed(self))
            RecipeAssemblyLine.consumeInputItems(buses, parallel, amounts, stored);
        else factoryautomation$committed = factoryautomation$dispatch
            .consumeBatch(self, factoryautomation$recipe, parallel);
    }

    @Redirect(
        method = "checkProcessing",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/util/GTRecipe$RecipeAssemblyLine;consumeInputFluids(Ljava/util/ArrayList;I[Lnet/minecraftforge/fluids/FluidStack;Ljava/util/Map;)V"))
    private void factoryautomation$settledFluids(ArrayList<MTEHatchInput> hatches, int parallel, FluidStack[] amounts,
        Map<Fluid, FluidStack> stored) {
        if (!factoryautomation$dispatch.managed(factoryautomation$self()))
            RecipeAssemblyLine.consumeInputFluids(hatches, parallel, amounts, stored);
    }

    @Inject(method = "checkProcessing", at = @At("RETURN"), cancellable = true)
    private void factoryautomation$finishProbe(CallbackInfoReturnable<CheckRecipeResult> callback) {
        MTEAssemblyLine self = factoryautomation$self();
        if (!factoryautomation$dispatch.managed(self)) return;
        if (callback.getReturnValue()
            .wasSuccessful() && !factoryautomation$committed) {
            self.mOutputItems = null;
            self.mMaxProgresstime = 0;
            self.lEUt = 0;
            callback.setReturnValue(CheckRecipeResultRegistry.INTERNAL_ERROR);
        }
        // Includes unused capacity when native output protection or batch timing reduces the final parallel.
        if (factoryautomation$dispatch.connected(self)) factoryautomation$dispatch.releasePending(self);
        factoryautomation$recipe = null;
    }

    @Inject(method = "onRunningTick", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$stopOffline(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        MTEAssemblyLine self = factoryautomation$self();
        if (factoryautomation$dispatch.managed(self) && !factoryautomation$dispatch.connected(self)) {
            boolean enabled = self.getBaseMetaTileEntity() != null && self.getBaseMetaTileEntity()
                .isAllowedToWork();
            self.stopMachine(SimpleShutDownReason.ofNormal("factoryautomation_assembly_disconnected"));
            if (enabled) self.getBaseMetaTileEntity()
                .enableWorking();
            callback.setReturnValue(false);
        }
    }
}
