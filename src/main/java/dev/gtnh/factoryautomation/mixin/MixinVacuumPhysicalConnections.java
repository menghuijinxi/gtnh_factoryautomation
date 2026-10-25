package dev.gtnh.factoryautomation.mixin;

import java.util.Collection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.gtnh.factoryautomation.vacuum.WirelessVacuumEndpoint;
import gregtech.common.tileentities.machines.multi.nanochip.factory.VacuumFactoryElement;
import gregtech.common.tileentities.machines.multi.nanochip.hatches.MTEHatchVacuumConveyor;

@Mixin(value = MTEHatchVacuumConveyor.class, remap = false)
public abstract class MixinVacuumPhysicalConnections {

    @Inject(method = "getNeighbours", at = @At("RETURN"))
    private void factoryautomation$wirelessOnly(Collection<VacuumFactoryElement> neighbours, CallbackInfo callback) {
        // Native hatches otherwise add one-way edges without consulting the other port's canConnectOnSide.
        neighbours.removeIf(element -> element instanceof WirelessVacuumEndpoint);
    }
}
