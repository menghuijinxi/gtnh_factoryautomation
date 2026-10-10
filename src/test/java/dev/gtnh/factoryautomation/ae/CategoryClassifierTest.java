package dev.gtnh.factoryautomation.ae;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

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
        assertEquals(ItemCategory.DUST_TINY.bit(), tiny);
        assertEquals(ItemCategory.DUST_SMALL.bit(), small);
        assertEquals(ItemCategory.DUST.bit(), normal);
        assertEquals(0, CategoryClassifier.oreName("dustPureIron") & compacting);
        assertEquals(0, CategoryClassifier.oreName("ingotIron") & compacting);
    }

    @Test
    public void normalDustSelectionExcludesSmallAndProcessingDustVariants() {
        int normal = ItemCategory.DUST.bit();
        for (String ore : new String[] { "dustIron", "dustCopper", "dustRedstone" }) {
            assertEquals(normal, CategoryClassifier.oreName(ore));
        }
        for (String ore : new String[] { "dustTinyIron", "dustSmallIron", "dustImpureIron", "dustPureIron",
            "dustRefinedIron" }) {
            int mask = CategoryClassifier.oreName(ore);
            assertEquals(ore, 0, mask & normal);
        }
        assertEquals(ItemCategory.DUST_PURE.bit(), CategoryClassifier.oreName("dustPureIron"));
        assertEquals(ItemCategory.DUST_IMPURE.bit(), CategoryClassifier.oreName("dustImpureIron"));
        assertEquals(0, CategoryClassifier.oreName("dustRefinedIron"));
    }

    @Test
    public void oreProcessingStagesRemainSeparateAndGemOresFollowSifterRecipes() {
        Set<String> siftable = SifterOreMaterials.fromOreNames(
            Arrays.asList(
                "crushedPurifiedDiamond",
                "crushedPurifiedRuby",
                "crushedPurifiedAddonGem",
                "gemIron",
                "crushedCopper",
                "dustPureGold",
                "crushedPurified"));
        // Add-on materials need no GT Materials enum entry, while unrelated sifter inputs are ignored.
        assertEquals(new HashSet<>(Arrays.asList("Diamond", "Ruby", "AddonGem")), siftable);
        String[] names = { "crushedIron", "crushedPurifiedIron", "crushedCentrifugedIron", "dustPureIron",
            "dustImpureIron", "crushedDiamond", "crushedPurifiedDiamond" };
        ItemCategory[] categories = { ItemCategory.CRUSHED, ItemCategory.CRUSHED_PURIFIED,
            ItemCategory.CRUSHED_CENTRIFUGED, ItemCategory.DUST_PURE, ItemCategory.DUST_IMPURE,
            ItemCategory.GEM_CRUSHED, ItemCategory.GEM_CRUSHED_PURIFIED };
        int stages = 0;
        for (ItemCategory category : categories) stages |= category.bit();
        for (int i = 0; i < names.length; i++) {
            int mask = CategoryClassifier.oreName(names[i], siftable::contains);
            assertEquals(names[i], categories[i].bit(), mask & stages);
            assertEquals(
                names[i],
                0,
                mask & (ItemCategory.ORE.bit() | ItemCategory.GEM.bit()
                    | ItemCategory.DUST.bit()
                    | ItemCategory.DUST_TINY.bit()
                    | ItemCategory.DUST_SMALL.bit()));
            assertEquals(names[i], 0, mask & ItemCategory.DUST_NORMAL.bit());
        }
        assertEquals(ItemCategory.GEM_CRUSHED.bit(), CategoryClassifier.oreName("crushedAddonGem", siftable::contains));
        assertEquals(
            ItemCategory.GEM_CRUSHED_PURIFIED.bit(),
            CategoryClassifier.oreName("crushedPurifiedRuby", siftable::contains));
        assertEquals(
            ItemCategory.CRUSHED_CENTRIFUGED.bit(),
            CategoryClassifier.oreName("crushedCentrifugedDiamond", siftable::contains));
    }

    @Test
    public void maceratorSelectionLeavesPurifiedGemOresForTheSifter() {
        Set<String> siftable = new HashSet<>(Arrays.asList("Diamond", "Ruby"));
        CategoryCandidates<String, String> network = new CategoryCandidates<>();
        for (String name : new String[] { "crushedPurifiedIron", "crushedCentrifugedIron", "crushedPurifiedDiamond",
            "crushedPurifiedRuby", "dustPureIron", "dustImpureIron", "dustIron" }) {
            network.put(name, name, CategoryClassifier.oreName(name, siftable::contains));
        }
        int macerator = ItemCategory.CRUSHED_PURIFIED.bit() | ItemCategory.CRUSHED_CENTRIFUGED.bit();
        Set<String> macerated = new HashSet<>();
        CategoryCandidates.Cursor cursor = new CategoryCandidates.Cursor();
        for (int i = 0; i < 6; i++) macerated.add(network.next(macerator, cursor));
        assertEquals(new HashSet<>(Arrays.asList("crushedPurifiedIron", "crushedCentrifugedIron")), macerated);
        assertEquals(2, network.selectedSize(ItemCategory.GEM_CRUSHED_PURIFIED.bit()));
        assertEquals("dustIron", network.next(ItemCategory.DUST.bit(), new CategoryCandidates.Cursor()));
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
