package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.gtnh.factoryautomation.monitor.ProductionContext;
import gregtech.api.metatileentity.implementations.MTEBasicMachineBronze;

@Mixin(value = MTEBasicMachineBronze.class, remap = false)
public abstract class MixinMonitorSteamMachine {

    @WrapMethod(method = "checkRecipe()I")
    private int factoryautomation$inputs(Operation<Integer> original) {
        MTEBasicMachineBronze machine = (MTEBasicMachineBronze) (Object) this;
        try (ProductionContext ignored = ProductionContext.begin(machine.getBaseMetaTileEntity(), false)) {
            return original.call();
        }
    }
}
