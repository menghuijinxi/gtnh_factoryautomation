package dev.gtnh.factoryautomation.ae;

import static org.junit.Assert.*;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class CategoryCardSettingsTest {

    @Test
    public void unconfiguredCardMatchesNothingAndSettingsSurviveCopies() {
        ItemStack card = new ItemStack(new Item());
        assertEquals(0, CategoryCardSettings.read(card));
        card.setTagCompound(new NBTTagCompound());
        card.getTagCompound()
            .setString("otherMod", "keep");
        int mask = ItemCategory.SWORD.bit() | ItemCategory.CHESTPLATE.bit() | ItemCategory.PLATE.bit();
        CategoryCardSettings.write(card, mask);
        assertEquals(mask, CategoryCardSettings.read(card.copy()));
        assertEquals(
            "keep",
            card.getTagCompound()
                .getString("otherMod"));
        assertEquals(ItemCategory.ALL, CategoryCardSettings.sanitize(-1));
    }
}
