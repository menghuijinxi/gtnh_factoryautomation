package dev.gtnh.factoryautomation.toolbag;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.gtnewhorizon.structurelib.util.InventoryUtility;

/** Expose carried bag contents through the projector's existing ordered inventory and stack-extractor APIs. */
public final class ToolBagMaterials implements InventoryUtility.InventoryProvider<ToolBagMaterials.Inventory> {

    public static final String KEY = "6000-factoryautomation-tool-bags";

    public static void register() {
        InventoryUtility.registerInventoryProvider(KEY, new ToolBagMaterials());
    }

    @Override
    public Inventory getInventory(EntityPlayerMP player) {
        return new Inventory(player);
    }

    @Override
    public void markDirty(Inventory inventory) {
        boolean changed = false;
        for (Bag bag : inventory.bags) {
            if (!bag.changed()) continue;
            bag.contents.write(bag.stack);
            changed = true;
        }
        if (changed) ToolBagRuntime.storageChanged(inventory.player);
    }

    public static final class Inventory implements Iterable<ItemStack> {

        private final EntityPlayerMP player;
        private final List<Bag> bags = new ArrayList<>();
        private final List<Entry> entries = new ArrayList<>();

        private Inventory(EntityPlayerMP player) {
            this.player = player;
            for (ItemStack stack : ToolBagRuntime.carriedBags(player)) {
                Bag bag = new Bag(stack);
                bags.add(bag);
                for (int slot = 0; slot < ToolBagContents.SIZE; slot++) {
                    if (bag.contents.get(slot) != null) entries.add(new Entry(bag, slot));
                }
            }
        }

        @Override
        public Iterator<ItemStack> iterator() {
            return new Iterator<>() {

                private int index;
                private Entry current;

                @Override
                public boolean hasNext() {
                    return index < entries.size();
                }

                @Override
                public ItemStack next() {
                    if (!hasNext()) throw new NoSuchElementException();
                    current = entries.get(index++);
                    return current.bag.contents.get(current.slot);
                }

                @Override
                public void remove() {
                    if (current == null) throw new IllegalStateException();
                    current.bag.contents.set(current.slot, null);
                    current = null;
                }
            };
        }
    }

    private static final class Bag {

        private final ItemStack stack;
        private final ToolBagContents contents;
        private final ItemStack[] original = new ItemStack[ToolBagContents.SIZE];

        private Bag(ItemStack stack) {
            this.stack = stack;
            contents = ToolBagContents.read(stack);
            for (int slot = 0; slot < original.length; slot++) {
                ItemStack item = contents.get(slot);
                if (item != null) original[slot] = item.copy();
            }
        }

        private boolean changed() {
            for (int slot = 0; slot < original.length; slot++) {
                if (!ItemStack.areItemStacksEqual(original[slot], contents.get(slot))) return true;
            }
            return false;
        }
    }

    private static final class Entry {

        private final Bag bag;
        private final int slot;

        private Entry(Bag bag, int slot) {
            this.bag = bag;
            this.slot = slot;
        }
    }
}
