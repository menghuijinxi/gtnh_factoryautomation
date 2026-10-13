package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;

import com.gtnewhorizon.structurelib.structure.IItemSource;

import dev.gtnh.factoryautomation.upgrade.MaterialSimulation;

/** Each exact item kind is requested once, even when used as both a block and a contained item. */
public final class BlueprintBill {

    public final List<Entry> entries = new ArrayList<>();

    public void add(ItemStack item, int count) {
        if (item == null || count <= 0) return;
        for (Entry entry : entries) {
            if (BlueprintState.matches(entry.item, item)) {
                entry.required = Math.addExact(entry.required, count);
                return;
            }
        }
        entries.add(new Entry(item, count));
    }

    public void query(IItemSource source, boolean creative) {
        for (Entry entry : entries) {
            entry.available = creative ? entry.required
                : amount(
                    MaterialSimulation
                        .query(source, stack -> BlueprintState.matches(entry.item, stack), entry.required),
                    entry.item);
        }
    }

    public boolean sufficient() {
        for (Entry entry : entries) if (entry.available < entry.required) return false;
        return true;
    }

    public int missing() {
        int count = 0;
        for (Entry entry : entries) count = Math.addExact(count, Math.max(0, entry.required - entry.available));
        return count;
    }

    public static int amount(Map<ItemStack, Integer> stock, ItemStack expected) {
        int count = 0;
        for (Map.Entry<ItemStack, Integer> supplied : stock.entrySet()) {
            if (supplied.getValue() != null && supplied.getValue() > 0
                && BlueprintState.matches(expected, supplied.getKey()))
                count = Math.addExact(count, supplied.getValue());
        }
        return count;
    }

    public static final class Entry {

        public final ItemStack item;
        public int required;
        public int available;

        Entry(ItemStack item, int count) {
            this.item = BlueprintItems.canonical(item);
            this.item.stackSize = 1;
            required = count;
        }
    }
}
