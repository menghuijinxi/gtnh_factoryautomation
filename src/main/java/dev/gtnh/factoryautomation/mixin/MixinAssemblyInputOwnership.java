package dev.gtnh.factoryautomation.mixin;

import net.minecraft.nbt.NBTTagCompound;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.gtnh.factoryautomation.assembly.AssemblyDispatchPort;
import dev.gtnh.factoryautomation.assembly.AssemblyInputBus;
import dev.gtnh.factoryautomation.assembly.AssemblyInputHatch;
import dev.gtnh.factoryautomation.assembly.AssemblyLineAccess;
import dev.gtnh.factoryautomation.assembly.AssemblyPatternInput;
import ggfab.mte.MTEAdvAssLine;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.shutdown.ShutDownReason;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gregtech.common.tileentities.machines.multi.MTEAssemblyLine;

@Mixin(value = MTEMultiBlockBase.class, remap = false)
public abstract class MixinAssemblyInputOwnership {

    @Inject(method = { "addInputBusToMachineList", "addInputHatchToMachineList" }, at = @At("HEAD"), cancellable = true)
    private void factoryautomation$exclusive(IGregTechTileEntity base, int texture,
        CallbackInfoReturnable<Boolean> callback) {
        if (base == null) return;
        Object part = base.getMetaTileEntity(), self = this;
        if (part instanceof AssemblyPatternInput || part instanceof AssemblyDispatchPort
            || (part instanceof AssemblyInputBus || part instanceof AssemblyInputHatch)
                && !(self instanceof MTEAdvAssLine || self instanceof MTEAssemblyLine))
            callback.setReturnValue(false);
    }

    @Inject(method = "checkStructure", at = @At("RETURN"))
    private void factoryautomation$brokenStructure(boolean force, IGregTechTileEntity base,
        CallbackInfoReturnable<Boolean> callback) {
        Object self = this;
        if (base != null && base.isServerSide()
            && !callback.getReturnValue()
            && self instanceof MTEMultiBlockBase line
            && self instanceof AssemblyLineAccess access
            && access.factoryautomation$assemblyState()
                .managed(line))
            line.stopMachine(ShutDownReasonRegistry.STRUCTURE_INCOMPLETE);
    }

    @Inject(method = "onRemoval", at = @At("HEAD"))
    private void factoryautomation$removed(CallbackInfo callback) {
        Object self = this;
        if (self instanceof MTEMultiBlockBase line && self instanceof AssemblyLineAccess access
            && line.getBaseMetaTileEntity() != null
            && line.getBaseMetaTileEntity()
                .isServerSide()
            && access.factoryautomation$assemblyState()
                .managed(line))
            access.factoryautomation$assemblyState()
                .abort(line);
    }

    @Inject(method = "stopMachine(Lgregtech/api/util/shutdown/ShutDownReason;)V", at = @At("HEAD"))
    private void factoryautomation$stopStandard(ShutDownReason reason, CallbackInfo callback) {
        Object self = this;
        if (self instanceof MTEAssemblyLine line && self instanceof AssemblyLineAccess access
            && access.factoryautomation$assemblyState()
                .managed(line)) {
            if ("factoryautomation_assembly_disconnected".equals(reason.getKey()))
                access.factoryautomation$assemblyState()
                    .interrupt(line);
            else access.factoryautomation$assemblyState()
                .abort(line);
        }
    }

    @Inject(method = "saveNBTData", at = @At("TAIL"))
    private void factoryautomation$saveStandard(NBTTagCompound tag, CallbackInfo callback) {
        Object self = this;
        if (self instanceof MTEAssemblyLine && self instanceof AssemblyLineAccess access)
            access.factoryautomation$assemblyState()
                .save(tag);
    }

    @Inject(method = "loadNBTData", at = @At("TAIL"))
    private void factoryautomation$loadStandard(NBTTagCompound tag, CallbackInfo callback) {
        Object self = this;
        if (self instanceof MTEAssemblyLine && self instanceof AssemblyLineAccess access)
            access.factoryautomation$assemblyState()
                .load(tag);
    }

    @Inject(method = "outputAfterRecipe", at = @At("HEAD"))
    private void factoryautomation$finalOutput(CallbackInfo callback) {
        Object self = this;
        if (self instanceof MTEAssemblyLine line && self instanceof AssemblyLineAccess access)
            access.factoryautomation$assemblyState()
                .completeBatch(line);
        if (self instanceof MTEAdvAssLine line && self instanceof AssemblyLineAccess access
            && access.factoryautomation$assemblyState()
                .managed(line)) {
            // Native progress completion emits the final batch through the base machine's output path.
            // Its last slice does not get another tick before checkProcessing clears the recipe.
            var recipe = ((AccessorAssemblyLine) line).factoryautomation$currentRecipe();
            if (recipe != null) access.factoryautomation$assemblyState()
                .complete(line, recipe.mInputs.length - 1);
        }
    }
}
