package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import dev.gtnh.factoryautomation.monitor.ProductionContext;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;
import gregtech.common.tileentities.machines.MTEHatchInputME;

@Mixin(value = { MTEHatchInputBusME.class, MTEHatchInputME.class }, remap = false)
public abstract class MixinMonitorMEInput {

    @SuppressWarnings({ "rawtypes", "unchecked" })
    @WrapOperation(
        method = "endRecipeProcessing",
        at = @At(
            value = "INVOKE",
            target = "Lappeng/util/Platform;poweredExtraction(Lappeng/api/networking/energy/IEnergySource;Lappeng/api/storage/IMEInventory;Lappeng/api/storage/data/IAEStack;Lappeng/api/networking/security/BaseActionSource;)Lappeng/api/storage/data/IAEStack;"))
    private IAEStack factoryautomation$extracted(IEnergySource energy, IMEInventory inventory, IAEStack request,
        BaseActionSource source, Operation<IAEStack> original) {
        IAEStack result = original.call(energy, inventory, request, source);
        if (result instanceof IAEItemStack item)
            ProductionContext.item(item.getItemStack(), result.getStackSize(), false);
        if (result instanceof IAEFluidStack fluid)
            ProductionContext.fluid(fluid.getFluidStack(), result.getStackSize(), false);
        return result;
    }
}
