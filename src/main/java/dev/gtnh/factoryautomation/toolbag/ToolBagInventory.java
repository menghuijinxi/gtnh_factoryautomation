package dev.gtnh.factoryautomation.toolbag;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

/** Bind storage edits to the live player slot: vanilla may copy the bag after opening its screen. */
public final class ToolBagInventory implements IInventory {

    private final EntityPlayer owner;
    private final int playerSlot;
    private final String identity;
    private final ToolBagContents contents;

    public ToolBagInventory(EntityPlayer owner, int playerSlot) {
        this.owner = owner;
        this.playerSlot = playerSlot;
        ItemStack bag = owner.inventory.getStackInSlot(playerSlot);
        // All opening paths must bind the server container before the first edit can generate an ID.
        if (!owner.worldObj.isRemote && ToolBagContents.isBag(bag)) ToolBagContents.ensureIdentity(bag);
        identity = ToolBagContents.identity(bag);
        contents = ToolBagContents.read(bag);
    }

    @Override
    public int getSizeInventory() {
        return ToolBagContents.SIZE;
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return contents.get(slot);
    }

    @Override
    public ItemStack decrStackSize(int slot, int amount) {
        ItemStack current = contents.get(slot);
        if (current == null || amount <= 0) return null;
        ItemStack result = current.stackSize <= amount ? contents.take(slot) : current.splitStack(amount);
        markDirty();
        return result;
    }

    @Override
    public ItemStack getStackInSlotOnClosing(int slot) {
        ItemStack result = contents.take(slot);
        markDirty();
        return result;
    }

    @Override
    public void setInventorySlotContents(int slot, ItemStack stack) {
        contents.set(slot, stack == null || stack.stackSize <= 0 ? null : stack);
        markDirty();
    }

    @Override
    public String getInventoryName() {
        return "container.factoryautomation.tool_bag";
    }

    @Override
    public boolean hasCustomInventoryName() {
        return false;
    }

    @Override
    public int getInventoryStackLimit() {
        return 64;
    }

    @Override
    public void markDirty() {
        if (owner.worldObj.isRemote || !isUseableByPlayer(owner)) return;
        contents.write(owner.inventory.getStackInSlot(playerSlot));
        owner.inventory.markDirty();
    }

    @Override
    public boolean isUseableByPlayer(EntityPlayer player) {
        ItemStack bag = owner.inventory.getStackInSlot(playerSlot);
        // The opening packet precedes the window's inventory snapshot. The client may initially see the old ID;
        // enforce identity on the server, which owns the actual bag and authorizes every edit.
        return player == owner && ToolBagContents.isBag(bag)
            && (owner.worldObj.isRemote || identity.equals(ToolBagContents.identity(bag)));
    }

    @Override
    public void openInventory() {}

    @Override
    public void closeInventory() {}

    @Override
    public boolean isItemValidForSlot(int slot, ItemStack stack) {
        return ToolBagContents.validSlot(slot) && ToolBagContents.mayStore(stack);
    }
}
