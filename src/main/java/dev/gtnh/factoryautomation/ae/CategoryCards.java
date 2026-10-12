package dev.gtnh.factoryautomation.ae;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import appeng.api.config.Upgrades;
import appeng.api.implementations.IUpgradeableHost;
import appeng.api.implementations.items.IUpgradeModule;
import appeng.api.storage.data.IAEItemStack;
import appeng.items.storage.ItemViewCell;
import appeng.util.prioitylist.IPartitionList;
import appeng.util.prioitylist.MergedPriorityList;
import appeng.util.prioitylist.OreFilteredList;
import dev.gtnh.factoryautomation.item.CategoryFilterCardItem;

public final class CategoryCards {

    private CategoryCards() {}

    public static boolean isCard(ItemStack stack) {
        return stack != null && stack.getItem() instanceof CategoryFilterCardItem;
    }

    public static ItemStack installed(IUpgradeableHost host) {
        return installed(host.getInventoryByName("upgrades"));
    }

    public static ItemStack installed(IInventory inventory) {
        if (inventory == null) return null;
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (isCard(stack)) return stack;
        }
        return null;
    }

    public static OreFilteredList partition(IInventory upgrades, String oreFilter) {
        ItemStack card = installed(upgrades);
        return card == null ? new OreFilteredList(oreFilter)
            : new CategoryPartitionList(CategoryCardSettings.read(card));
    }

    /** Native view-cell assembly must ignore any old regex when the installed filter is a category card. */
    public static String viewOreFilter(ItemViewCell cell, ItemStack stack) {
        return installed(cell.getUpgradesInventory(stack)) == null ? cell.getOreFilter(stack) : "";
    }

    public static void addViewCategories(ItemStack[] cells, IPartitionList<IAEItemStack> filter) {
        if (!(filter instanceof MergedPriorityList<?>)) return;
        MergedPriorityList<IAEItemStack> merged = (MergedPriorityList<IAEItemStack>) filter;
        for (ItemStack stack : cells) {
            if (stack == null || !(stack.getItem() instanceof ItemViewCell cell) || !cell.getViewMode(stack)) continue;
            IInventory upgrades = cell.getUpgradesInventory(stack);
            ItemStack card = installed(upgrades);
            if (card == null) continue;
            boolean inverted = false;
            for (int i = 0; i < upgrades.getSizeInventory(); i++) {
                ItemStack upgrade = upgrades.getStackInSlot(i);
                if (upgrade != null && upgrade.getItem() instanceof IUpgradeModule module
                    && module.getType(upgrade) == Upgrades.INVERTER) inverted = true;
            }
            merged.addNewList(new CategoryPartitionList(CategoryCardSettings.read(card)), !inverted);
        }
    }
}
