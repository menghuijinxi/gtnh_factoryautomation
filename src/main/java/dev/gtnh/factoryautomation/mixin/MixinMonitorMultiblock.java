package dev.gtnh.factoryautomation.mixin;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.gtnh.factoryautomation.monitor.ProductionContext;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

@Mixin(value = MTEMultiBlockBase.class, remap = false)
public abstract class MixinMonitorMultiblock {

    @WrapMethod(method = "checkRecipe()Z")
    private boolean factoryautomation$inputs(Operation<Boolean> original) {
        MTEMultiBlockBase self = (MTEMultiBlockBase) (Object) this;
        try (ProductionContext ignored = ProductionContext.begin(self.getBaseMetaTileEntity(), false)) {
            return original.call();
        }
    }

    @WrapOperation(
        method = "runMachine",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/metatileentity/implementations/MTEMultiBlockBase;addItemOutputs([Lnet/minecraft/item/ItemStack;)Z"))
    private boolean factoryautomation$items(MTEMultiBlockBase machine, ItemStack[] stacks,
        Operation<Boolean> original) {
        try (ProductionContext ignored = ProductionContext.begin(machine.getBaseMetaTileEntity(), true)) {
            return original.call(machine, stacks);
        }
    }

    @WrapOperation(
        method = "runMachine",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/metatileentity/implementations/MTEMultiBlockBase;addFluidOutputs([Lnet/minecraftforge/fluids/FluidStack;)Z"))
    private boolean factoryautomation$fluids(MTEMultiBlockBase machine, FluidStack[] stacks,
        Operation<Boolean> original) {
        try (ProductionContext ignored = ProductionContext.begin(machine.getBaseMetaTileEntity(), true)) {
            return original.call(machine, stacks);
        }
    }
}
