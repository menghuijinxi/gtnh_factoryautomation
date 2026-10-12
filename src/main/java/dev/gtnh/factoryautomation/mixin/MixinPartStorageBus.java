package dev.gtnh.factoryautomation.mixin;

import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import appeng.parts.automation.PartUpgradeable;
import appeng.parts.misc.PartStorageBus;
import appeng.util.prioitylist.OreFilteredList;
import dev.gtnh.factoryautomation.ae.CategoryCards;

@Mixin(value = PartStorageBus.class, remap = false)
public abstract class MixinPartStorageBus extends PartUpgradeable {

    protected MixinPartStorageBus(ItemStack stack) {
        super(stack);
    }

    @Redirect(
        method = "getInternalHandler",
        at = @At(value = "NEW", target = "appeng/util/prioitylist/OreFilteredList"))
    private OreFilteredList factoryautomation$categoryPartition(String filter) {
        // Build the filter with the native handler, before it publishes inventory changes or caches its contents.
        return CategoryCards.partition(getInventoryByName("upgrades"), filter);
    }
}
