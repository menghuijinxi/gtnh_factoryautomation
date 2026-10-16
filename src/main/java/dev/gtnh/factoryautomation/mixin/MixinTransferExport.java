package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import appeng.api.config.Actionable;
import appeng.api.config.InsertionMode;
import appeng.api.storage.data.IAEStack;
import appeng.parts.automation.PartBaseExportBus;
import appeng.util.InventoryAdaptor;
import dev.gtnh.factoryautomation.ae.diagnostic.TransferObservations;

@Mixin(value = PartBaseExportBus.class, remap = false)
public abstract class MixinTransferExport {

    @Redirect(
        method = { "pushItemIntoTarget", "injectCraftedItems" },
        at = @At(
            value = "INVOKE",
            target = "Lappeng/util/InventoryAdaptor;addStack(Lappeng/api/storage/data/IAEStack;Lappeng/api/config/InsertionMode;)Lappeng/api/storage/data/IAEStack;"))
    private IAEStack<?> factoryautomation$export(InventoryAdaptor adaptor, IAEStack<?> stack, InsertionMode mode) {
        if (!TransferObservations.watching(this)) return adaptor.addStack(stack, mode);
        return TransferObservations.insertion(this, stack, Actionable.MODULATE, () -> adaptor.addStack(stack, mode));
    }
}
