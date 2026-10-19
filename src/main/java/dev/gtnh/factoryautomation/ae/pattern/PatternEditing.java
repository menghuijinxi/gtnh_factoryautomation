package dev.gtnh.factoryautomation.ae.pattern;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;

import appeng.api.AEApi;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEStack;
import appeng.api.util.IInterfaceViewable;
import appeng.items.misc.ItemEncodedUltimatePattern;

/** Shared native pattern scaling and compare-before-write transaction for the web and game terminals. */
public final class PatternEditing {

    private PatternEditing() {}

    public static ItemStack scale(ItemStack original, ICraftingPatternDetails details, long numerator,
        long denominator) {
        if (details == null || details.isCraftable()) throw new PatternRecipe.Failure("pattern_amount_processing_only");
        if (java.util.Arrays.stream(details.getAEOutputs())
            .noneMatch(s -> s != null && s.getStackSize() > 0))
            throw new PatternRecipe.Failure("invalid_pattern_amount");
        NBTTagList in = scaled(details.getAEInputs(), numerator, denominator);
        NBTTagList out = scaled(details.getAEOutputs(), numerator, denominator);
        ItemStack result = original.getItem() instanceof ItemEncodedUltimatePattern ? original.copy()
            : AEApi.instance()
                .definitions()
                .items()
                .encodedUltimatePattern()
                .maybeStack(1)
                .orNull();
        if (result == null || original.getTagCompound() == null) throw new PatternRecipe.Failure("invalid_pattern");
        NBTTagCompound tag = (NBTTagCompound) original.getTagCompound()
            .copy();
        tag.setTag("in", in);
        tag.setTag("out", out);
        result.setTagCompound(tag);
        return result;
    }

    private static NBTTagList scaled(IAEStack<?>[] stacks, long numerator, long denominator) {
        NBTTagList tags = new NBTTagList();
        for (IAEStack<?> stack : PatternAmounts.scale(stacks, numerator, denominator))
            tags.appendTag(stack == null ? new NBTTagCompound() : stack.toNBTGeneric());
        return tags;
    }

    public static ItemStack replace(IInterfaceViewable provider, int slot, ItemStack expected, ItemStack replacement,
        World world) {
        IInventory inventory = provider.getPatterns();
        if (slot < 0 || slot >= Math.min(provider.numSlots(), inventory.getSizeInventory())
            || !ItemStack.areItemStacksEqual(expected, inventory.getStackInSlot(slot)))
            throw new PatternRecipe.Failure("slot_changed");
        if (!(replacement.getItem() instanceof ICraftingPatternItem item)
            || item.getPatternForItem(replacement.copy(), world) == null
            || !inventory.isItemValidForSlot(slot, replacement)) throw new PatternRecipe.Failure("invalid_pattern");
        if (!ItemStack.areItemStacksEqual(expected, inventory.getStackInSlot(slot)))
            throw new PatternRecipe.Failure("slot_changed");
        ItemStack original = inventory.getStackInSlot(slot);
        try {
            inventory.setInventorySlotContents(slot, replacement);
            if (!ItemStack.areItemStacksEqual(replacement, inventory.getStackInSlot(slot)))
                throw new PatternRecipe.Failure("interface_write_failed");
            inventory.markDirty();
            provider.getTileEntity()
                .markDirty();
        } catch (RuntimeException failure) {
            try {
                ItemStack current = inventory.getStackInSlot(slot);
                if (current == null || ItemStack.areItemStacksEqual(replacement, current)) {
                    inventory.setInventorySlotContents(slot, original);
                    inventory.markDirty();
                }
            } catch (RuntimeException rollback) {
                failure.addSuppressed(rollback);
            }
            throw new PatternRecipe.Failure("interface_write_failed");
        }
        return replacement;
    }
}
