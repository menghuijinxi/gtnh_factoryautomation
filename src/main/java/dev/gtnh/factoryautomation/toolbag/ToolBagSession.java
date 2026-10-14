package dev.gtnh.factoryautomation.toolbag;

import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/** Persistent bag custody while its selected item is genuinely equipped, rather than simulated by a wrapper. */
public final class ToolBagSession {

    private static final String EQUIPPED = "factoryautomation:toolBagSession";
    public final ItemStack bag;
    public final String token;
    public int playerSlot;
    public int selectedSlot;

    public ToolBagSession(ItemStack bag, int playerSlot) {
        this(
            bag,
            UUID.randomUUID()
                .toString(),
            playerSlot,
            -1);
    }

    private ToolBagSession(ItemStack bag, String token, int playerSlot, int selectedSlot) {
        this.bag = bag;
        this.token = token;
        this.playerSlot = playerSlot;
        this.selectedSlot = selectedSlot;
    }

    public static boolean isEquipped(ItemStack stack) {
        return stack != null && stack.hasTagCompound()
            && stack.getTagCompound()
                .hasKey(EQUIPPED, 8);
    }

    public boolean owns(ItemStack stack) {
        return isEquipped(stack) && token.equals(
            stack.getTagCompound()
                .getString(EQUIPPED));
    }

    public static ItemStack plain(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return null;
        ItemStack copy = stack.copy();
        clearMarker(copy);
        return copy;
    }

    /** Call only after checking custody, or on a copy that is being returned to storage. */
    static boolean clearMarker(ItemStack stack) {
        if (stack == null || !stack.hasTagCompound()) return false;
        boolean changed = isEquipped(stack);
        stack.getTagCompound()
            .removeTag(EQUIPPED);
        if (stack.getTagCompound()
            .hasNoTags()) stack.setTagCompound(null);
        return changed;
    }

    /** Empty targets are rejected before returning the current item, so a stale wheel cannot lose or move it. */
    public ItemStack select(int slot, ItemStack equipped) {
        if (slot == selectedSlot && owns(equipped)) return equipped;
        ToolBagContents contents = ToolBagContents.read(bag);
        ItemStack target = contents.get(slot);
        if (target == null || !ToolBagContents.validSlot(slot)) return null;
        if (selectedSlot >= 0) contents.set(selectedSlot, plain(equipped));
        target = contents.take(slot);
        contents.write(bag);
        selectedSlot = slot;
        if (!target.hasTagCompound()) target.setTagCompound(new NBTTagCompound());
        target.getTagCompound()
            .setString(EQUIPPED, token);
        return target;
    }

    public ItemStack finish(ItemStack equipped) {
        ToolBagContents contents = ToolBagContents.read(bag);
        if (ToolBagContents.validSlot(selectedSlot)) contents.set(selectedSlot, plain(equipped));
        contents.write(bag);
        selectedSlot = -1;
        return bag;
    }

    /** Q removes only part of a stack before the toss event. Put both parts back and drop the complete bag. */
    public ItemStack finishDropped(ItemStack dropped, ItemStack remainder) {
        ItemStack whole = plain(dropped);
        ItemStack left = owns(remainder) ? plain(remainder) : null;
        if (whole != null && left != null && whole.isItemEqual(left) && ItemStack.areItemStackTagsEqual(whole, left)) {
            whole.stackSize += left.stackSize;
        }
        return finish(whole);
    }

    public NBTTagCompound write() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("bag", bag.writeToNBT(new NBTTagCompound()));
        tag.setString("token", token);
        tag.setInteger("playerSlot", playerSlot);
        tag.setInteger("selectedSlot", selectedSlot);
        return tag;
    }

    public static ToolBagSession read(NBTTagCompound tag) {
        ItemStack bag = ItemStack.loadItemStackFromNBT(tag.getCompoundTag("bag"));
        int playerSlot = tag.getInteger("playerSlot");
        int selectedSlot = tag.getInteger("selectedSlot");
        String token = tag.getString("token");
        if (!ToolBagContents.isBag(bag) || token.isEmpty()
            || playerSlot < 0
            || playerSlot >= 36
            || !ToolBagContents.validSlot(selectedSlot)) return null;
        return new ToolBagSession(bag, token, playerSlot, selectedSlot);
    }
}
