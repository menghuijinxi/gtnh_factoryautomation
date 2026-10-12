package dev.gtnh.factoryautomation.mixin;

import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.storage.data.IAEItemStack;
import appeng.items.storage.ItemViewCell;
import appeng.util.prioitylist.IPartitionList;
import dev.gtnh.factoryautomation.ae.CategoryCards;

@Mixin(value = ItemViewCell.class, remap = false)
public abstract class MixinItemViewCell {

    @Redirect(
        method = "createFilter",
        at = @At(
            value = "INVOKE",
            target = "Lappeng/items/storage/ItemViewCell;getOreFilter(Lnet/minecraft/item/ItemStack;)Ljava/lang/String;"))
    private static String factoryautomation$ignoreOldRegex(ItemViewCell cell, ItemStack stack) {
        return CategoryCards.viewOreFilter(cell, stack);
    }

    @Inject(method = "createFilter", at = @At("RETURN"))
    private static void factoryautomation$categoryPartition(ItemStack[] cells,
        CallbackInfoReturnable<IPartitionList<IAEItemStack>> callback) {
        CategoryCards.addViewCategories(cells, callback.getReturnValue());
    }
}
