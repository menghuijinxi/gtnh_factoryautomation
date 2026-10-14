package dev.gtnh.factoryautomation.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagInventory;
import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;

public final class ContainerToolBag extends Container {

    private final ToolBagInventory storage;
    private final int bagSlot;

    public ContainerToolBag(EntityPlayer player, int bagSlot) {
        ToolBagRuntime.prepareStorage(player);
        this.bagSlot = bagSlot;
        storage = new ToolBagInventory(player, bagSlot);
        for (int row = 0; row < 6; row++) {
            for (int column = 0; column < 9; column++) {
                addSlotToContainer(new Slot(storage, row * 9 + column, 8 + column * 18, 24 + row * 18) {

                    @Override
                    public boolean isItemValid(ItemStack stack) {
                        return ToolBagContents.mayStore(stack);
                    }
                });
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++)
                addPlayerSlot(player, column + (row + 1) * 9, 8 + column * 18, 156 + row * 18);
        }
        for (int column = 0; column < 9; column++) addPlayerSlot(player, column, 8 + column * 18, 214);
    }

    private void addPlayerSlot(EntityPlayer player, int index, int x, int y) {
        addSlotToContainer(new Slot(player.inventory, index, x, y) {

            @Override
            public boolean canTakeStack(EntityPlayer owner) {
                return index != bagSlot;
            }

            @Override
            public boolean isItemValid(ItemStack stack) {
                return index != bagSlot && super.isItemValid(stack);
            }
        });
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return storage.isUseableByPlayer(player);
    }

    @Override
    public ItemStack slotClick(int slot, int button, int mode, EntityPlayer player) {
        if (!canInteractWith(player) || mode == 2 && button == bagSlot) return null;
        if (slot >= ToolBagContents.SIZE && slot < inventorySlots.size()
            && ((Slot) inventorySlots.get(slot)).getSlotIndex() == bagSlot) return null;
        return super.slotClick(slot, button, mode, player);
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        if (!canInteractWith(player) || index < 0 || index >= inventorySlots.size()) return null;
        Slot slot = (Slot) inventorySlots.get(index);
        if (!slot.getHasStack() || !slot.canTakeStack(player)) return null;
        ItemStack stack = slot.getStack();
        ItemStack original = stack.copy();
        if (index < ToolBagContents.SIZE) {
            if (!mergeItemStack(stack, ToolBagContents.SIZE, inventorySlots.size(), true)) return null;
        } else
            if (!ToolBagContents.mayStore(stack) || !mergeItemStack(stack, 0, ToolBagContents.SIZE, false)) return null;
        if (stack.stackSize <= 0) slot.putStack(null);
        else slot.onSlotChanged();
        return original;
    }
}
