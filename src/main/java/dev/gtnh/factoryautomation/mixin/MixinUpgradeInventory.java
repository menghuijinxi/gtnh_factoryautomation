package dev.gtnh.factoryautomation.mixin;

import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.parts.automation.PartExportBus;
import appeng.parts.automation.UpgradeInventory;
import appeng.tile.inventory.IAEAppEngInventory;
import dev.gtnh.factoryautomation.ae.CategoryCards;

@Mixin(value = UpgradeInventory.class, remap = false)
public abstract class MixinUpgradeInventory {

    @Shadow
    @Final
    private IAEAppEngInventory parent;

    @Inject(method = "isItemValidForSlot", at = @At("HEAD"), cancellable = true, remap = true)
    private void factoryautomation$onlyItemExports(int slot, ItemStack stack,
        CallbackInfoReturnable<Boolean> callback) {
        if (CategoryCards.isCard(stack) && !(parent instanceof PartExportBus)) callback.setReturnValue(false);
    }
}
