package dev.gtnh.factoryautomation.assembly;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.util.GTUtility;

/** Real stacks, including NBT and large GT stack sizes, used by reservations and refunds. */
public final class AssemblyStacks {

    public final List<ItemStack> items = new ArrayList<>();
    public final List<FluidStack> fluids = new ArrayList<>();

    public void add(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return;
        int left = stack.stackSize;
        for (ItemStack current : items) {
            if (!GTUtility.areStacksEqual(current, stack)) continue;
            int moved = Math.min(left, Integer.MAX_VALUE - current.stackSize);
            current.stackSize += moved;
            left -= moved;
            if (left == 0) return;
        }
        ItemStack copy = stack.copy();
        copy.stackSize = left;
        items.add(copy);
    }

    public void add(FluidStack stack) {
        if (stack == null || stack.amount <= 0) return;
        int left = stack.amount;
        for (FluidStack current : fluids) {
            if (!current.isFluidEqual(stack)) continue;
            int moved = Math.min(left, Integer.MAX_VALUE - current.amount);
            current.amount += moved;
            left -= moved;
            if (left == 0) return;
        }
        FluidStack copy = stack.copy();
        copy.amount = left;
        fluids.add(copy);
    }

    public boolean empty() {
        items.removeIf(s -> s.stackSize <= 0);
        fluids.removeIf(s -> s.amount <= 0);
        return items.isEmpty() && fluids.isEmpty();
    }

    public NBTTagCompound save() {
        NBTTagCompound tag = new NBTTagCompound();
        NBTTagList itemTags = new NBTTagList();
        for (ItemStack stack : items) itemTags.appendTag(GTUtility.saveItem(stack));
        tag.setTag("items", itemTags);
        NBTTagList fluidTags = new NBTTagList();
        for (FluidStack stack : fluids) fluidTags.appendTag(stack.writeToNBT(new NBTTagCompound()));
        tag.setTag("fluids", fluidTags);
        return tag;
    }

    public static AssemblyStacks load(NBTTagCompound tag) {
        AssemblyStacks stacks = new AssemblyStacks();
        NBTTagList items = tag.getTagList("items", 10);
        for (int i = 0; i < items.tagCount(); i++) stacks.add(GTUtility.loadItem(items.getCompoundTagAt(i)));
        NBTTagList fluids = tag.getTagList("fluids", 10);
        for (int i = 0; i < fluids.tagCount(); i++)
            stacks.add(FluidStack.loadFluidStackFromNBT(fluids.getCompoundTagAt(i)));
        return stacks;
    }
}
