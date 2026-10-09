package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import appeng.api.config.Actionable;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import dev.gtnh.factoryautomation.upgrade.MaterialSimulation;

/** Scope reservations to our upgrade queries; projector calls and actual withdrawals retain their normal behavior. */
@Pseudo
@Mixin(targets = "net.glease.structurecompat.MEInventoryStackExtractor", remap = false)
public abstract class MixinMEInventoryStackExtractor {

    @Redirect(
        method = "extractFromMEInventory",
        at = @At(
            value = "INVOKE",
            target = "Lappeng/api/storage/IMEInventoryHandler;extractItems(Lappeng/api/storage/data/IAEStack;Lappeng/api/config/Actionable;Lappeng/api/networking/security/BaseActionSource;)Lappeng/api/storage/data/IAEStack;"))
    private static IAEStack<?> factoryautomation$reserveSimulatedItems(IMEInventoryHandler<IAEItemStack> inventory,
        IAEStack<?> stack, Actionable mode, BaseActionSource source) {
        IAEItemStack request = (IAEItemStack) stack;
        if (!MaterialSimulation.isActive()) return inventory.extractItems(request, mode, source);
        IAEItemStack[] result = { null };
        long extracted = MaterialSimulation
            .extract(inventory, request.getItemStack(), request.getStackSize(), count -> {
                result[0] = inventory.extractItems(
                    request.copy()
                        .setStackSize(count),
                    mode,
                    source);
                return result[0] == null ? 0 : result[0].getStackSize();
            });
        return extracted == 0 ? null
            : result[0].copy()
                .setStackSize(extracted);
    }
}
