package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.gtnh.factoryautomation.monitor.MonitorOutputTransactions;
import gregtech.api.interfaces.IOutputHatchTransaction;
import gregtech.api.util.FluidEjectionHelper;

@Mixin(value = FluidEjectionHelper.class, remap = false)
public abstract class MixinMonitorFluidEjection {

    @ModifyExpressionValue(
        method = "<init>(Ljava/util/List;ZZ)V",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/interfaces/IOutputHatch;createTransaction()Lgregtech/api/interfaces/IOutputHatchTransaction;"))
    private IOutputHatchTransaction factoryautomation$transaction(IOutputHatchTransaction original) {
        return MonitorOutputTransactions.fluid(original);
    }
}
