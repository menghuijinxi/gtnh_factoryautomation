package dev.gtnh.factoryautomation.ae;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import appeng.api.implementations.IUpgradeableHost;
import dev.gtnh.factoryautomation.item.CategoryFilterCardItem;

public final class CategoryCards {

    private CategoryCards() {}

    public static boolean isCard(ItemStack stack) {
        return stack != null && stack.getItem() instanceof CategoryFilterCardItem;
    }

    public static ItemStack installed(IUpgradeableHost host) {
        IInventory inventory = host.getInventoryByName("upgrades");
        if (inventory == null) return null;
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (isCard(stack)) return stack;
        }
        return null;
    }
}
