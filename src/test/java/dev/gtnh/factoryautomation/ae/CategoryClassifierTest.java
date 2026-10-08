package dev.gtnh.factoryautomation.ae;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.HashSet;

import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class CategoryClassifierTest {

    @Test
    public void swordsIgnoreMaterialWearAndEnchantmentTags() {
        CategoryClassifier classifier = new CategoryClassifier(stack -> 0);
        ItemStack iron = new ItemStack(new ItemSword(Item.ToolMaterial.IRON), 1, 20);
        ItemStack gold = new ItemStack(new ItemSword(Item.ToolMaterial.GOLD), 1, 4);
        gold.setTagCompound(new NBTTagCompound());
        gold.getTagCompound()
            .setString("customEnchantment", "different");
        assertTrue((classifier.classify(iron) & ItemCategory.SWORD.bit()) != 0);
        assertTrue((classifier.classify(gold) & ItemCategory.SWORD.bit()) != 0);
        assertEquals(classifier.classify(gold), classifier.classify(new ItemStack(gold.getItem())));
    }

    @Test
    public void armorUsesEquipmentSlotRatherThanMaterialOrName() {
        CategoryClassifier classifier = new CategoryClassifier(stack -> 0);
        for (int slot = 0; slot < 4; slot++) {
            ItemStack armor = new ItemStack(new ItemArmor(ItemArmor.ArmorMaterial.IRON, 0, slot));
            assertEquals(ItemCategory.values()[ItemCategory.HELMET.ordinal() + slot].bit(), classifier.classify(armor));
        }
    }

    @Test
    public void subtypeMetadataIsPreservedAndUnselectedNBTIsUnchanged() {
        Item subtype = new Item() {

            @Override
            public java.util.Set<String> getToolClasses(ItemStack stack) {
                return new HashSet<>(Arrays.asList(stack.getItemDamage() == 1 ? "sword" : "pickaxe"));
            }
        }.setHasSubtypes(true);
        CategoryClassifier classifier = new CategoryClassifier(stack -> 0);
        assertEquals(ItemCategory.SWORD.bit(), classifier.classify(new ItemStack(subtype, 1, 1)));
        assertEquals(ItemCategory.PICKAXE.bit(), classifier.classify(new ItemStack(subtype, 1, 2)));
    }

    @Test
    public void materialCategoriesCoverSmallDustAndDensePlatesWithoutRegex() {
        assertEquals(ItemCategory.PLATE.bit(), CategoryClassifier.oreName("plateDenseSteel"));
        assertEquals(ItemCategory.ORE.bit(), CategoryClassifier.oreName("oreNetherCopper"));
        assertEquals(0, CategoryClassifier.oreName("toolHeadSwordIron"));
    }

    @Test
    public void dustSizesCanBeExportedForCompactingWithoutIncludingFinishedDust() {
        int compacting = ItemCategory.DUST_TINY.bit() | ItemCategory.DUST_SMALL.bit();
        int tiny = CategoryClassifier.oreName("dustTinyIron");
        int small = CategoryClassifier.oreName("dustSmallIron");
        int normal = CategoryClassifier.oreName("dustIron");
        assertTrue((tiny & compacting) != 0);
        assertTrue((small & compacting) != 0);
        assertEquals(0, normal & compacting);
        for (int dust : new int[] { tiny, small, normal, CategoryClassifier.oreName("dustPureIron") }) {
            assertTrue((dust & ItemCategory.DUST.bit()) != 0);
        }
        assertEquals(0, CategoryClassifier.oreName("ingotIron") & compacting);
    }

    @Test
    public void normalDustSelectionExcludesSmallAndProcessingDustVariants() {
        int normal = ItemCategory.DUST_NORMAL.bit();
        for (String ore : new String[] { "dustIron", "dustCopper", "dustRedstone" }) {
            assertEquals(ItemCategory.DUST.bit() | normal, CategoryClassifier.oreName(ore));
        }
        for (String ore : new String[] { "dustTinyIron", "dustSmallIron", "dustImpureIron", "dustPureIron",
            "dustRefinedIron" }) {
            int mask = CategoryClassifier.oreName(ore);
            assertEquals(ore, 0, mask & normal);
            assertTrue(ore, (mask & ItemCategory.DUST.bit()) != 0);
        }
    }

    @Test
    public void tinkersFamiliesAreRecognizedWithoutLoadingOptionalModClasses() {
        assertEquals(ItemCategory.SWORD.bit(), CategoryClassifier.modClassCategory("tconstruct.items.tools.Rapier"));
        assertEquals(ItemCategory.SWORD.bit(), CategoryClassifier.modClassCategory("tconstruct.items.tools.Cleaver"));
        assertEquals(ItemCategory.BOW.bit(), CategoryClassifier.modClassCategory("tconstruct.items.tools.BowBase"));
        assertEquals(0, CategoryClassifier.modClassCategory("some.mod.ItemSwordPart"));
        assertEquals(
            ItemCategory.HOE.bit() | ItemCategory.AXE.bit() | ItemCategory.SHOVEL.bit(),
            CategoryClassifier.modClassCategory("tconstruct.items.tools.Mattock"));
    }

    @Test
    public void classificationIsCachedAcrossThousandsOfEnchantedAndDamagedVariants() {
        java.util.concurrent.atomic.AtomicInteger evaluations = new java.util.concurrent.atomic.AtomicInteger();
        CategoryClassifier classifier = new CategoryClassifier(stack -> {
            evaluations.incrementAndGet();
            return 0;
        });
        Item sword = new ItemSword(Item.ToolMaterial.IRON);
        for (int i = 0; i < 10000; i++) {
            ItemStack variant = new ItemStack(sword, 1, i % 200);
            variant.setTagCompound(new NBTTagCompound());
            variant.getTagCompound()
                .setInteger("enchantVariant", i);
            assertEquals(ItemCategory.SWORD.bit(), classifier.classify(variant));
        }
        assertEquals(1, evaluations.get());
    }
}
