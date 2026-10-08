package dev.gtnh.factoryautomation.ae;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import dev.gtnh.factoryautomation.gui.ContainerCategoryCard;

public class CategoryCardSyncTest {

    @Test
    public void signedVanillaProgressPacketsPreserveCategoriesAboveBitFifteen() {
        ContainerCategoryCard container = new ContainerCategoryCard();
        container.updateProgressBar(0, (short) ItemCategory.ALL);
        container.updateProgressBar(1, (short) (ItemCategory.ALL >>> 16));
        assertEquals(ItemCategory.ALL, container.selected());
        int selection = ItemCategory.SWORD.bit() | ItemCategory.PLATE.bit()
            | ItemCategory.DUST_TINY.bit()
            | ItemCategory.DUST_SMALL.bit()
            | ItemCategory.DUST_NORMAL.bit();
        container.updateProgressBar(0, (short) selection);
        container.updateProgressBar(1, (short) (selection >>> 16));
        assertEquals(selection, container.selected());
        container.updateProgressBar(0, 0);
        container.updateProgressBar(1, 0);
        assertEquals(0, container.selected());
    }
}
