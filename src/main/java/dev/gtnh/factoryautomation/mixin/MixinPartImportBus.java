package dev.gtnh.factoryautomation.mixin;

import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.config.FuzzyMode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.parts.automation.PartBaseImportBus;
import appeng.parts.automation.PartImportBus;
import appeng.util.InventoryAdaptor;
import dev.gtnh.factoryautomation.ae.CategoryCardSettings;
import dev.gtnh.factoryautomation.ae.CategoryCards;
import dev.gtnh.factoryautomation.ae.CategoryImports;
import dev.gtnh.factoryautomation.ae.CategoryPartitionList;

@Mixin(value = PartImportBus.class, remap = false)
public abstract class MixinPartImportBus extends PartBaseImportBus<IAEItemStack> {

    protected MixinPartImportBus(ItemStack stack) {
        super(stack);
    }

    @Inject(method = "doOreDict", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$importCategories(Object target, IMEMonitor<IAEItemStack> inventory,
        IEnergyGrid energy, FuzzyMode fuzzy, CallbackInfoReturnable<Boolean> callback) {
        ItemStack card = CategoryCards.installed(this);
        if (card == null) return;
        callback.setReturnValue(true);
        int mask = CategoryCardSettings.read(card);
        if (mask == 0 || !(target instanceof InventoryAdaptor adaptor)) return;
        CategoryImports.importMatching(
            mask,
            adaptor,
            () -> itemToSend,
            stack -> importStuff(adaptor, stack, inventory, energy, fuzzy));
    }

    @Inject(method = "canInsert", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$filterFuzzyImports(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        ItemStack card = CategoryCards.installed(this);
        if (card != null && !CategoryPartitionList.matches(CategoryCardSettings.read(card), stack))
            callback.setReturnValue(false);
    }
}
