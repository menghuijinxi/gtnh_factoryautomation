package dev.gtnh.factoryautomation.blueprint;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import appeng.items.AEBaseCell;

/** Empty AE cells acquire bookkeeping tags when inspected; those tags do not change their physical requirements. */
final class BlueprintItems {

    private BlueprintItems() {}

    static ItemStack canonical(ItemStack original) {
        ItemStack item = original.copy();
        NBTTagCompound tag = item.getTagCompound();
        if (tag == null || !(item.getItem() instanceof AEBaseCell)) return item;
        for (String key : new String[] { "it", "ic", "ft", "fc", "cellRestrictionTypes", "cellRestrictionAmount" })
            if (tag.hasKey(key, 99) && tag.getLong(key) == 0) tag.removeTag(key);
        for (String key : new String[] { "upgrades", "list", "config" }) {
            NBTBase value = tag.getTag(key);
            if (value != null && empty(value)) tag.removeTag(key);
        }
        if (tag.hasKey("OreFilter", 8) && tag.getString("OreFilter")
            .isEmpty()) tag.removeTag("OreFilter");
        if ("IGNORE_ALL".equals(tag.getString("FuzzyMode"))) tag.removeTag("FuzzyMode");
        // Native cell inspection creates a root compound even when it contains no data.
        if (tag.hasNoTags()) item.setTagCompound(null);
        return item;
    }

    private static boolean empty(NBTBase value) {
        if (value instanceof NBTTagCompound compound) {
            for (Object key : compound.func_150296_c()) if (!empty(compound.getTag((String) key))) return false;
            return true;
        }
        if (value instanceof NBTTagList list) {
            if (list.tagCount() == 0) return true;
            if (list.func_150303_d() != 10) return false;
            for (int i = 0; i < list.tagCount(); i++) if (!empty(list.getCompoundTagAt(i))) return false;
            return true;
        }
        return false;
    }
}
