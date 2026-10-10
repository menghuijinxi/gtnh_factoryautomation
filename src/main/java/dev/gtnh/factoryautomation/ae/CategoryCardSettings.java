package dev.gtnh.factoryautomation.ae;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

public final class CategoryCardSettings {

    private static final String TAG = "factoryautomationCategories";

    private CategoryCardSettings() {}

    public static int sanitize(int mask) {
        if ((mask & ItemCategory.DUST_NORMAL.bit()) != 0) mask |= ItemCategory.DUST.bit();
        return mask & ItemCategory.ALL;
    }

    public static int read(ItemStack stack) {
        return stack == null || !stack.hasTagCompound() ? 0
            : sanitize(
                stack.getTagCompound()
                    .getInteger(TAG));
    }

    public static void write(ItemStack stack, int mask) {
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound()
            .setInteger(TAG, sanitize(mask));
    }
}
