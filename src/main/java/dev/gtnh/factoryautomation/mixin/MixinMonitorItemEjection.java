package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.gtnh.factoryautomation.monitor.MonitorOutputTransactions;
import gregtech.api.interfaces.IOutputBusTransaction;
import gregtech.api.util.ItemEjectionHelper;

@Mixin(value = ItemEjectionHelper.class, remap = false)
public abstract class MixinMonitorItemEjection {

    @ModifyExpressionValue(
        method = "<init>(Ljava/util/List;ZZ)V",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/interfaces/IOutputBus;createTransaction()Lgregtech/api/interfaces/IOutputBusTransaction;"))
    private IOutputBusTransaction factoryautomation$transaction(IOutputBusTransaction original) {
        return MonitorOutputTransactions.item(original);
    }
}
