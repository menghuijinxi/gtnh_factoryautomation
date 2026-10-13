package dev.gtnh.factoryautomation.ae.wireless;

import java.util.Collections;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.ShapelessRecipes;
import net.minecraft.nbt.NBTTagCompound;

/** One device in any crafting slot resets its settings without changing its wireless variant. */
public final class WirelessResetRecipe extends ShapelessRecipes {

    // GT keeps installed covers/upgrades in its item drop rather than dropping them separately like AE.
    private static final String[] GT_ATTACHMENTS = { "gt.covers", "mLockUpgrade", "mOtherUpgrades", "baseCapacity" };
    private final boolean gtHatch;

    public WirelessResetRecipe(ItemStack device, boolean gtHatch) {
        super(clean(device), Collections.singletonList(clean(device)));
        this.gtHatch = gtHatch;
    }

    @Override
    public ItemStack getCraftingResult(InventoryCrafting inventory) {
        ItemStack result = super.getCraftingResult(inventory);
        if (!gtHatch) return result;
        for (int slot = 0; slot < inventory.getSizeInventory(); slot++) {
            ItemStack input = inventory.getStackInSlot(slot);
            if (input == null || !input.hasTagCompound()) continue;
            NBTTagCompound retained = new NBTTagCompound();
            for (String key : GT_ATTACHMENTS) {
                if (input.getTagCompound()
                    .hasKey(key))
                    retained.setTag(
                        key,
                        input.getTagCompound()
                            .getTag(key)
                            .copy());
            }
            if (!retained.hasNoTags()) result.setTagCompound(retained);
            break;
        }
        return result;
    }

    private static ItemStack clean(ItemStack device) {
        ItemStack result = device.copy();
        result.stackSize = 1;
        result.setTagCompound(null);
        return result;
    }
}
