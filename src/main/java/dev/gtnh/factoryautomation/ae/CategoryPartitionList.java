package dev.gtnh.factoryautomation.ae;

import net.minecraft.item.ItemStack;

import appeng.api.storage.data.IAEItemStack;
import appeng.util.prioitylist.OreFilteredList;

/** Dynamic partitions use AE's ore-filter list contract, including inverter and storage extraction settings. */
public final class CategoryPartitionList extends OreFilteredList {

    private static CategoryClassifier sharedClassifier = new CategoryClassifier();
    private final int mask;
    private final CategoryClassifier classifier;

    public CategoryPartitionList(int mask) {
        this(mask, sharedClassifier);
    }

    CategoryPartitionList(int mask, CategoryClassifier classifier) {
        super("");
        this.mask = CategoryCardSettings.sanitize(mask);
        this.classifier = classifier;
    }

    public boolean matches(ItemStack stack) {
        return mask != 0 && stack != null && stack.getItem() != null && (classifier.classify(stack) & mask) != 0;
    }

    public static boolean matches(int mask, ItemStack stack) {
        return mask != 0 && stack != null && stack.getItem() != null && (sharedClassifier.classify(stack) & mask) != 0;
    }

    @Override
    public boolean isListed(IAEItemStack input) {
        return input != null && matches(input.getItemStack());
    }

    @Override
    public boolean isEmpty() {
        // An installed card with no selected categories is an active match-nothing filter, not "accept everything".
        return false;
    }

    public static void clearCache() {
        sharedClassifier = new CategoryClassifier();
    }
}
