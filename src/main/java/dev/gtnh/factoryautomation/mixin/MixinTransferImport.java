package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.data.IAEStack;
import appeng.parts.automation.PartImportBus;
import appeng.util.Platform;
import dev.gtnh.factoryautomation.ae.diagnostic.TransferObservations;

@Mixin(value = PartImportBus.class, remap = false)
public abstract class MixinTransferImport {

    @SuppressWarnings({ "rawtypes", "unchecked" })
    @Redirect(
        method = "importStuff",
        at = @At(
            value = "INVOKE",
            target = "Lappeng/util/Platform;poweredInsert(Lappeng/api/networking/energy/IEnergySource;Lappeng/api/storage/IMEInventory;Lappeng/api/storage/data/IAEStack;Lappeng/api/networking/security/BaseActionSource;)Lappeng/api/storage/data/IAEStack;"))
    private IAEStack<?> factoryautomation$import(IEnergySource energy, IMEInventory inventory, IAEStack<?> stack,
        BaseActionSource source) {
        if (!TransferObservations.watching(this)) return Platform.poweredInsert(energy, inventory, stack, source);
        return TransferObservations.insertion(
            this,
            stack,
            Actionable.MODULATE,
            () -> Platform.poweredInsert(energy, inventory, stack, source));
    }
}
