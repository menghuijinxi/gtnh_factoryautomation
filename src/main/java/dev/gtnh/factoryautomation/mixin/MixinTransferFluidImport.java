package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.glodblock.github.common.parts.PartFluidImportBus;

import appeng.api.config.Actionable;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEStack;
import dev.gtnh.factoryautomation.ae.diagnostic.TransferObservations;

@Mixin(value = PartFluidImportBus.class, remap = false)
public abstract class MixinTransferFluidImport {

    @SuppressWarnings({ "rawtypes", "unchecked" })
    @Redirect(
        method = "importStuff",
        at = @At(
            value = "INVOKE",
            target = "Lappeng/api/storage/IMEMonitor;injectItems(Lappeng/api/storage/data/IAEStack;Lappeng/api/config/Actionable;Lappeng/api/networking/security/BaseActionSource;)Lappeng/api/storage/data/IAEStack;"))
    private IAEStack<?> factoryautomation$import(IMEMonitor inventory, IAEStack<?> stack, Actionable mode,
        BaseActionSource source) {
        if (mode != Actionable.MODULATE || !TransferObservations.watching(this))
            return inventory.injectItems(stack, mode, source);
        return TransferObservations.insertion(this, stack, mode, () -> inventory.injectItems(stack, mode, source));
    }
}
