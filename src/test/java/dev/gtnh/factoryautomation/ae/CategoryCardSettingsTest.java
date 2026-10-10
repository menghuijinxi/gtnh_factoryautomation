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

    @Test
    public void legacyCardsKeepSelectionsAndNewHighestCategorySurvivesSaving() {
        ItemStack card = new ItemStack(new Item());
        card.setTagCompound(new NBTTagCompound());
        // Literal persisted bits from 0.7.0: sword, all dusts, tiny dusts and the old normal-dust alias.
        int legacy = 0x00A40001;
        card.getTagCompound()
            .setInteger("factoryautomationCategories", legacy);
        int migrated = ItemCategory.SWORD.bit() | ItemCategory.DUST.bit() | ItemCategory.DUST_TINY.bit();
        assertEquals(migrated, CategoryCardSettings.read(card));
        assertEquals(
            ItemCategory.SWORD.bit() | ItemCategory.DUST.bit()
                | ItemCategory.DUST_TINY.bit()
                | ItemCategory.DUST_NORMAL.bit(),
            legacy);
        int selected = legacy | ItemCategory.GEM_CRUSHED_PURIFIED.bit() | ItemCategory.DUST_IMPURE.bit();
        CategoryCardSettings.write(card, selected);
        int expected = migrated | ItemCategory.GEM_CRUSHED_PURIFIED.bit() | ItemCategory.DUST_IMPURE.bit();
        assertEquals(expected, CategoryCardSettings.read(card.copy()));
        assertEquals(expected, CategoryCardSettings.sanitize(selected | Integer.MIN_VALUE));
        CategoryCardSettings.write(card, ItemCategory.DUST_NORMAL.bit());
        assertEquals(ItemCategory.DUST.bit(), CategoryCardSettings.read(card.copy()));
        assertEquals(
            ItemCategory.DUST.bit(),
            card.getTagCompound()
                .getInteger("factoryautomationCategories"));
        assertEquals(ItemCategory.DUST.bit(), CategoryCardSettings.sanitize(1 << 18));
    }
}
