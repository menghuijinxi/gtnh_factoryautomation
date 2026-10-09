package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import dev.gtnh.factoryautomation.upgrade.MaterialSimulation.InventoryIdentity;

@Pseudo
@Mixin(
    targets = "net.glease.structurecompat.WirelessTerminalStackExtractor$ExtractionFilteredMEInventoryHandler",
    remap = false)
public abstract class MixinFilteredMEInventory implements InventoryIdentity {

    @Shadow
    @Final
    private IMEMonitor<IAEItemStack> rawInventory;

    @Override
    public Object materialInventoryIdentity() {
        return rawInventory;
    }
}
