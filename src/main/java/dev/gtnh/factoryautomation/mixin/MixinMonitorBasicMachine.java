package dev.gtnh.factoryautomation.mixin;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.gtnh.factoryautomation.monitor.ProductionContext;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;

@Mixin(value = MTEBasicMachine.class, remap = false)
public abstract class MixinMonitorBasicMachine {

    @WrapMethod(method = "checkRecipe(Z)I")
    private int factoryautomation$inputs(boolean skipOverclock, Operation<Integer> original) {
        MTEBasicMachine self = (MTEBasicMachine) (Object) this;
        try (ProductionContext ignored = ProductionContext.begin(self.getBaseMetaTileEntity(), false)) {
            return original.call(skipOverclock);
        }
    }

    @WrapOperation(
        method = "onPostTick",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/metatileentity/implementations/MTEBasicMachine;checkRecipe()I"))
    private int factoryautomation$virtualRecipe(MTEBasicMachine machine, Operation<Integer> original) {
        try (ProductionContext ignored = ProductionContext.begin(machine.getBaseMetaTileEntity(), false)) {
            return original.call(machine);
        }
    }

    @WrapOperation(
        method = "onPostTick",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/interfaces/tileentity/IGregTechTileEntity;addStackToSlot(ILnet/minecraft/item/ItemStack;)Z"))
    private boolean factoryautomation$output(IGregTechTileEntity tile, int slot, ItemStack stack,
        Operation<Boolean> original) {
        int before = stack == null ? 0 : stack.stackSize;
        boolean result = original.call(tile, slot, stack);
        if (result && stack != null) {
            try (ProductionContext ignored = ProductionContext.begin(tile, true)) {
                ProductionContext.item(stack, before, true);
            }
        }
        return result;
    }

    @WrapOperation(
        method = "onPostTick",
        at = @At(value = "INVOKE", target = "Ljava/util/Arrays;fill([Ljava/lang/Object;Ljava/lang/Object;)V"))
    private void factoryautomation$fluid(Object[] array, Object value, Operation<Void> original) {
        MTEBasicMachine self = (MTEBasicMachine) (Object) this;
        // Only the completion branch clears outputs while progress is complete; recipe failure also calls Arrays.fill.
        if (self.mMaxProgresstime > 0 && self.mProgresstime >= self.mMaxProgresstime
            && self.mOutputFluid != null
            && self.getDrainableStack() != null
            && self.mOutputFluid.isFluidEqual(self.getDrainableStack())) {
            FluidStack produced = self.mOutputFluid;
            try (ProductionContext ignored = ProductionContext.begin(self.getBaseMetaTileEntity(), true)) {
                ProductionContext.fluid(produced, produced.amount, true);
            }
        }
        original.call(array, value);
    }
}
