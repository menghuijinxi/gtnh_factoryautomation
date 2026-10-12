package dev.gtnh.factoryautomation.ae;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemFishingRod;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemHoe;
import net.minecraft.item.ItemPickaxe;
import net.minecraft.item.ItemShears;
import net.minecraft.item.ItemSpade;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.item.ItemTool;
import net.minecraftforge.oredict.OreDictionary;

/** Type / tool-class / ore-prefix classification, independent of translated names and enchantments. */
public final class CategoryClassifier {

    private final Map<Item, Map<Integer, Integer>> cache = Collections.synchronizedMap(new IdentityHashMap<>());
    private final ToIntFunction<ItemStack> materialCategories;

    public CategoryClassifier() {
        this(CategoryClassifier::materialCategories);
    }

    CategoryClassifier(ToIntFunction<ItemStack> materialCategories) {
        this.materialCategories = materialCategories;
    }

    public int classify(ItemStack stack) {
        Item item = stack.getItem();
        // Damageable items without subtypes use damage for wear, not for a distinct category.
        int variant = item.isDamageable() && !item.getHasSubtypes() ? 0 : stack.getItemDamage();
        // Integrated servers and client view cells may query the shared classifier on separate threads.
        Map<Integer, Integer> variants = cache.computeIfAbsent(item, ignored -> new ConcurrentHashMap<>());
        return variants.computeIfAbsent(variant, ignored -> classifyUncached(stack));
    }

    private int classifyUncached(ItemStack stack) {
        Item item = stack.getItem();
        int mask = 0;
        boolean modTool = false;
        for (Class<?> type = item.getClass(); type != null; type = type.getSuperclass()) {
            mask |= modClassCategory(type.getName());
            modTool |= type.getName()
                .equals("tconstruct.library.tools.ToolCore")
                || type.getName()
                    .equals("gregtech.api.items.MetaGeneratedTool");
        }
        if (item instanceof ItemSword) mask |= ItemCategory.SWORD.bit();
        if (item instanceof ItemBow) mask |= ItemCategory.BOW.bit();
        if (item instanceof ItemArmor) {
            int slot = ((ItemArmor) item).armorType;
            if (slot >= 0 && slot <= 3) mask |= ItemCategory.values()[ItemCategory.HELMET.ordinal() + slot].bit();
        }
        if (item instanceof ItemPickaxe) mask |= ItemCategory.PICKAXE.bit();
        if (item instanceof ItemAxe) mask |= ItemCategory.AXE.bit();
        if (item instanceof ItemSpade) mask |= ItemCategory.SHOVEL.bit();
        if (item instanceof ItemHoe) mask |= ItemCategory.HOE.bit();
        if (item instanceof ItemShears) mask |= ItemCategory.SHEARS.bit();
        if (item instanceof ItemFishingRod) mask |= ItemCategory.FISHING_ROD.bit();
        Set<String> tools = item.getToolClasses(stack);
        mask |= toolClasses(tools);
        if (mask == 0 && (modTool || item instanceof ItemTool || item.isItemTool(stack) || !tools.isEmpty())) {
            mask |= ItemCategory.OTHER_TOOL.bit();
        }
        if (item instanceof ItemFood) mask |= ItemCategory.FOOD.bit();
        if (item instanceof ItemBlock) mask |= ItemCategory.BLOCK.bit();
        return mask | materialCategories.applyAsInt(stack);
    }

    private static int materialCategories(ItemStack stack) {
        int mask = 0;
        for (int oreId : OreDictionary.getOreIDs(stack)) mask |= oreName(OreDictionary.getOreName(oreId));
        return mask;
    }

    public static int toolClasses(Set<String> classes) {
        int mask = 0;
        for (String type : classes) {
            switch (type) {
                case "sword":
                    mask |= ItemCategory.SWORD.bit();
                    break;
                case "bow":
                    mask |= ItemCategory.BOW.bit();
                    break;
                case "pickaxe":
                    mask |= ItemCategory.PICKAXE.bit();
                    break;
                case "axe":
                    mask |= ItemCategory.AXE.bit();
                    break;
                case "shovel":
                case "spade":
                    mask |= ItemCategory.SHOVEL.bit();
                    break;
                case "hoe":
                    mask |= ItemCategory.HOE.bit();
                    break;
                case "shears":
                    mask |= ItemCategory.SHEARS.bit();
                    break;
                default:
                    break;
            }
        }
        return mask;
    }

    public static int oreName(String name) {
        return oreName(name, SifterOreMaterials::contains);
    }

    static int oreName(String name, Predicate<String> siftable) {
        // These stages share prefixes between ordinary ores and gem ores. Resolve the most specific first.
        if (name.startsWith("crushedCentrifuged")) return ItemCategory.CRUSHED_CENTRIFUGED.bit();
        if (name.startsWith("crushedPurified"))
            return siftable.test(name.substring("crushedPurified".length())) ? ItemCategory.GEM_CRUSHED_PURIFIED.bit()
                : ItemCategory.CRUSHED_PURIFIED.bit();
        if (name.startsWith("crushed"))
            return siftable.test(name.substring("crushed".length())) ? ItemCategory.GEM_CRUSHED.bit()
                : ItemCategory.CRUSHED.bit();
        if (name.startsWith("ore")) return ItemCategory.ORE.bit();
        if (name.startsWith("ingot")) return ItemCategory.INGOT.bit();
        if (name.startsWith("nugget")) return ItemCategory.NUGGET.bit();
        if (name.startsWith("dustTiny")) return ItemCategory.DUST_TINY.bit();
        if (name.startsWith("dustSmall")) return ItemCategory.DUST_SMALL.bit();
        if (name.startsWith("dustImpure")) return ItemCategory.DUST_IMPURE.bit();
        if (name.startsWith("dustPure")) return ItemCategory.DUST_PURE.bit();
        if (name.startsWith("dustRefined")) return 0;
        if (name.startsWith("dust")) return ItemCategory.DUST.bit();
        if (name.startsWith("gem")) return ItemCategory.GEM.bit();
        if (name.startsWith("plate")) return ItemCategory.PLATE.bit();
        return 0;
    }

    /** Exact, verified TConstruct class families: no optional mod class is linked or loaded here. */
    public static int modClassCategory(String name) {
        switch (name) {
            case "tconstruct.items.tools.Broadsword":
            case "tconstruct.items.tools.Longsword":
            case "tconstruct.items.tools.Rapier":
            case "tconstruct.items.tools.Cutlass":
            case "tconstruct.items.tools.Cleaver":
            case "tconstruct.items.tools.Dagger":
                return ItemCategory.SWORD.bit();
            case "tconstruct.items.tools.BowBase":
            case "tconstruct.weaponry.weapons.ShortBow":
            case "tconstruct.weaponry.weapons.LongBow":
                return ItemCategory.BOW.bit();
            case "tconstruct.items.tools.Pickaxe":
            case "tconstruct.items.tools.Hammer":
                return ItemCategory.PICKAXE.bit();
            case "tconstruct.items.tools.Hatchet":
            case "tconstruct.items.tools.LumberAxe":
                return ItemCategory.AXE.bit();
            case "tconstruct.items.tools.Shovel":
            case "tconstruct.items.tools.Excavator":
                return ItemCategory.SHOVEL.bit();
            case "tconstruct.items.tools.Mattock":
                return ItemCategory.HOE.bit() | ItemCategory.AXE.bit() | ItemCategory.SHOVEL.bit();
            default:
                return 0;
        }
    }
}
