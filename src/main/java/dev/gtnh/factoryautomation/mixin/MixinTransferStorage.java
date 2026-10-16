package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import appeng.api.config.Actionable;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEStack;
import appeng.me.storage.MEInventoryHandler;
import dev.gtnh.factoryautomation.ae.diagnostic.TransferObservations;

@Mixin(value = MEInventoryHandler.class, remap = false)
public abstract class MixinTransferStorage {

    @SuppressWarnings({ "rawtypes", "unchecked" })
    @Redirect(
        method = "injectItems",
        at = @At(
            value = "INVOKE",
            target = "Lappeng/api/storage/IMEInventoryHandler;injectItems(Lappeng/api/storage/data/IAEStack;Lappeng/api/config/Actionable;Lappeng/api/networking/security/BaseActionSource;)Lappeng/api/storage/data/IAEStack;"))
    private IAEStack<?> factoryautomation$insert(IMEInventoryHandler inventory, IAEStack<?> stack, Actionable mode,
        BaseActionSource source) {
        if (mode != Actionable.MODULATE || !TransferObservations.watching(this))
            return inventory.injectItems(stack, mode, source);
        return TransferObservations.insertion(this, stack, mode, () -> inventory.injectItems(stack, mode, source));
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    @Redirect(
        method = "extractItems",
        at = @At(
            value = "INVOKE",
            target = "Lappeng/api/storage/IMEInventoryHandler;extractItems(Lappeng/api/storage/data/IAEStack;Lappeng/api/config/Actionable;Lappeng/api/networking/security/BaseActionSource;)Lappeng/api/storage/data/IAEStack;"))
    private IAEStack<?> factoryautomation$extract(IMEInventoryHandler inventory, IAEStack<?> stack, Actionable mode,
        BaseActionSource source) {
        if (mode != Actionable.MODULATE || !TransferObservations.watching(this))
            return inventory.extractItems(stack, mode, source);
        return TransferObservations.extraction(this, stack, mode, () -> inventory.extractItems(stack, mode, source));
    }
}
