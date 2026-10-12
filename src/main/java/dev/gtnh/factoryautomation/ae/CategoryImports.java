package dev.gtnh.factoryautomation.ae;

import java.util.function.IntSupplier;
import java.util.function.Predicate;

import appeng.api.storage.data.IAEItemStack;
import appeng.util.inv.ItemSlot;

/** Select source slots; the caller performs AE's normal powered import and failed-insert recovery. */
public final class CategoryImports {

    private CategoryImports() {}

    public static void importMatching(int mask, Iterable<ItemSlot> slots, IntSupplier remaining,
        Predicate<IAEItemStack> importStack) {
        if (mask == 0) return;
        CategoryPartitionList filter = new CategoryPartitionList(mask);
        for (ItemSlot slot : slots) {
            if (remaining.getAsInt() <= 0) break;
            IAEItemStack stack = slot.getAEItemStack();
            if (!slot.isExtractable() || !filter.isListed(stack)) continue;
            while (remaining.getAsInt() > 0) {
                int before = remaining.getAsInt();
                if (importStack.test(stack) || remaining.getAsInt() >= before) break;
            }
        }
    }
}
