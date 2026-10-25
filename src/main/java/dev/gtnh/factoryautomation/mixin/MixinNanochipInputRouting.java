package dev.gtnh.factoryautomation.mixin;

import java.util.ArrayList;
import java.util.Map;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import gregtech.common.tileentities.machines.multi.nanochip.MTENanochipAssemblyComplex;
import gregtech.common.tileentities.machines.multi.nanochip.hatches.MTEHatchVacuumConveyor;
import gregtech.common.tileentities.machines.multi.nanochip.util.VacuumConveyorHatchMap;

@Mixin(value = MTENanochipAssemblyComplex.class, remap = false)
public abstract class MixinNanochipInputRouting {

    @Shadow
    @Final
    private VacuumConveyorHatchMap<MTEHatchVacuumConveyor> vacuumConveyors;

    @Inject(method = "processRealItemInputs", at = @At("HEAD"))
    private void factoryautomation$refreshColors(CallbackInfo callback) {
        for (Map.Entry<Byte, ArrayList<MTEHatchVacuumConveyor>> entry : vacuumConveyors.hatchMap()
            .entrySet()) {
            for (MTEHatchVacuumConveyor hatch : entry.getValue()) {
                if (!hatch.isValid() || hatch.getColorization() == entry.getKey()) continue;
                // Native routing only repairs a bucket after finding it. A newly painted color has no bucket,
                // and native fixConsistency also skips the unpainted (-1) bucket. Reindex before lookup instead.
                ArrayList<MTEHatchVacuumConveyor> hatches = new ArrayList<>();
                for (ArrayList<MTEHatchVacuumConveyor> group : vacuumConveyors.allHatches()) hatches.addAll(group);
                vacuumConveyors.clear();
                for (MTEHatchVacuumConveyor current : hatches) {
                    if (current.isValid()) vacuumConveyors.addHatch(current);
                }
                return;
            }
        }
    }
}
