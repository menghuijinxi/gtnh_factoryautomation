package dev.gtnh.factoryautomation.mixin;

import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.api.config.Settings;
import appeng.api.config.YesNo;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.parts.automation.PartBaseExportBus;
import appeng.parts.automation.PartExportBus;
import dev.gtnh.factoryautomation.ae.CategoryCandidates;
import dev.gtnh.factoryautomation.ae.CategoryCardSettings;
import dev.gtnh.factoryautomation.ae.CategoryCards;
import dev.gtnh.factoryautomation.ae.CategoryNetworkIndex;

@Mixin(value = PartExportBus.class, remap = false)
public abstract class MixinPartExportBus extends PartBaseExportBus<IAEItemStack> {

    @Unique
    private final CategoryCandidates.Cursor factoryautomation$cursor = new CategoryCandidates.Cursor();

    protected MixinPartExportBus(ItemStack stack) {
        super(stack);
    }

    @Inject(method = "doOreDict", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$exportCategories(IEnergyGrid energy, IMEMonitor<IAEItemStack> inventory,
        CallbackInfo callback) {
        ItemStack card = CategoryCards.installed(this);
        if (card == null) return;
        callback.cancel();
        int mask = CategoryCardSettings.read(card);
        if (mask == 0 || inventory == null || getConfigManager().getSetting(Settings.CRAFT_ONLY) == YesNo.YES) return;
        CategoryNetworkIndex index = CategoryNetworkIndex.get(inventory);
        // Fixed work bound even for full targets / huge networks. Cursor continues next wake-up.
        int attempts = Math.min(128, index.selectedSize(mask));
        for (int i = 0; i < attempts && itemToSend > 0; i++) {
            IAEItemStack stack = index.next(mask, factoryautomation$cursor);
            if (stack == null) break;
            pushItemIntoTarget(energy, inventory, stack);
        }
    }
}
