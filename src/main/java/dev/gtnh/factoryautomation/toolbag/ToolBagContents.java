package dev.gtnh.factoryautomation.toolbag;

import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import dev.gtnh.factoryautomation.FactoryAutomation;

/** The bag contains stored stacks only. An equipped stack has one owner: the player's real inventory. */
public final class ToolBagContents {

    public static final int SIZE = 54;
    private static final String CONTENTS = "factoryautomation:toolBag";
    private final ItemStack[] stacks = new ItemStack[SIZE];

    public static boolean isBag(ItemStack stack) {
        return stack != null && stack.getItem() != null && stack.getItem() == FactoryAutomation.toolBag;
    }

    public static boolean mayStore(ItemStack stack) {
        return stack != null && stack.stackSize > 0 && !isBag(stack) && !ToolBagSession.isEquipped(stack);
    }

    public static ToolBagContents read(ItemStack bag) {
        ToolBagContents contents = new ToolBagContents();
        if (bag == null || !bag.hasTagCompound()) return contents;
        NBTTagList entries = bag.getTagCompound()
            .getCompoundTag(CONTENTS)
            .getTagList("items", 10);
        for (int i = 0; i < entries.tagCount(); i++) {
            NBTTagCompound entry = entries.getCompoundTagAt(i);
            int slot = entry.getInteger("slot");
            ItemStack stack = ItemStack.loadItemStackFromNBT(entry);
            if (validSlot(slot) && mayStore(stack)) contents.set(slot, stack);
        }
        return contents;
    }

    public static String identity(ItemStack bag) {
        return bag == null || !bag.hasTagCompound() ? ""
            : bag.getTagCompound()
                .getCompoundTag(CONTENTS)
                .getString("id");
    }

    public static String ensureIdentity(ItemStack bag) {
        NBTTagCompound tag = tag(bag);
        if (tag.getString("id")
            .isEmpty())
            tag.setString(
                "id",
                UUID.randomUUID()
                    .toString());
        return tag.getString("id");
    }

    public static int revision(ItemStack bag) {
        return bag == null || !bag.hasTagCompound() ? 0
            : bag.getTagCompound()
                .getCompoundTag(CONTENTS)
                .getInteger("revision");
    }

    public void write(ItemStack bag) {
        NBTTagList entries = new NBTTagList();
        for (int slot = 0; slot < SIZE; slot++) {
            if (stacks[slot] == null || stacks[slot].stackSize <= 0) continue;
            NBTTagCompound entry = new NBTTagCompound();
            stacks[slot].writeToNBT(entry);
            entry.setInteger("slot", slot);
            entries.appendTag(entry);
        }
        NBTTagCompound tag = tag(bag);
        tag.setTag("items", entries);
        tag.setInteger("revision", tag.getInteger("revision") + 1);
        ensureIdentity(bag);
    }

    private static NBTTagCompound tag(ItemStack bag) {
        if (!bag.hasTagCompound()) bag.setTagCompound(new NBTTagCompound());
        NBTTagCompound root = bag.getTagCompound();
        if (!root.hasKey(CONTENTS, 10)) root.setTag(CONTENTS, new NBTTagCompound());
        return root.getCompoundTag(CONTENTS);
    }

    public static boolean validSlot(int slot) {
        return slot >= 0 && slot < SIZE;
    }

    public ItemStack get(int slot) {
        return validSlot(slot) ? stacks[slot] : null;
    }

    public void set(int slot, ItemStack stack) {
        if (!validSlot(slot)) throw new IllegalArgumentException("Invalid tool bag slot: " + slot);
        if (stack != null && !mayStore(stack))
            throw new IllegalArgumentException("Cannot nest or store an equipped bag");
        if (stack != null && stack.stackSize > Math.min(64, stack.getMaxStackSize()))
            throw new IllegalArgumentException("Stack exceeds its original limit");
        stacks[slot] = stack;
    }

    public ItemStack take(int slot) {
        ItemStack stack = get(slot);
        if (validSlot(slot)) stacks[slot] = null;
        return stack;
    }

    public int occupied() {
        int count = 0;
        for (ItemStack stack : stacks) if (stack != null && stack.stackSize > 0) count++;
        return count;
    }
}
