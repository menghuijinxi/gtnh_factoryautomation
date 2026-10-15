package dev.gtnh.factoryautomation.blueprint;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingMedium;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.util.inv.MEInventoryCrafting;
import appeng.util.item.AEItemStack;
import dev.gtnh.factoryautomation.FactoryAutomation;

/** A private, persisted processing pattern. Its inputs are returned to the CPU rather than consumed. */
public final class BlueprintBatchPattern implements ICraftingPatternDetails {

    private static final String KEY = "blueprintMaterialPattern";
    private static final String RECEIPT = "blueprintMaterialReceipt";
    private final ItemStack encoded;
    private final IAEItemStack[] inputs;
    private final IAEItemStack[] outputs;

    public BlueprintBatchPattern(String name, List<ItemStack> materials) {
        this(name, materials, "");
    }

    public BlueprintBatchPattern(String name, List<ItemStack> materials, String owner) {
        this(name, materials, owner, null);
    }

    public BlueprintBatchPattern(String name, List<ItemStack> materials, String owner, IAEItemStack existingReceipt) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString(
            "batch",
            UUID.randomUUID()
                .toString());
        NBTTagList list = new NBTTagList();
        for (ItemStack item : materials) list.appendTag(BlueprintState.writeItem(item));
        tag.setTag("inputs", list);
        ItemStack receipt;
        if (existingReceipt != null) {
            if (!ownedBy(existingReceipt, UUID.fromString(owner)))
                throw new IllegalArgumentException("Invalid blueprint material owner");
            receipt = existingReceipt.getItemStack()
                .copy();
            receipt.stackSize = 1;
        } else {
            receipt = new ItemStack(Items.paper);
            receipt.setStackDisplayName(name + " · 蓝图材料备料");
            receipt.getTagCompound()
                .setString(
                    RECEIPT,
                    UUID.randomUUID()
                        .toString());
            receipt.getTagCompound()
                .setString("blueprintMaterialOwner", owner);
        }
        tag.setTag("output", BlueprintState.writeItem(receipt));
        encoded = new ItemStack(FactoryAutomation.blueprintTool);
        encoded.setTagCompound(new NBTTagCompound());
        encoded.getTagCompound()
            .setTag(KEY, tag);
        inputs = readInputs(tag);
        outputs = new IAEItemStack[] { AEItemStack.create(receipt) };
    }

    private BlueprintBatchPattern(ItemStack item) {
        encoded = item.copy();
        NBTTagCompound tag = encoded.getTagCompound()
            .getCompoundTag(KEY);
        inputs = readInputs(tag);
        outputs = new IAEItemStack[] { AEItemStack.create(BlueprintState.readItem(tag.getCompoundTag("output"))) };
        if (inputs.length == 0 || outputs[0] == null || !isReceipt(outputs[0]))
            throw new IllegalArgumentException("Invalid blueprint material pattern");
    }

    public static BlueprintBatchPattern read(ItemStack item) {
        if (item == null || !item.hasTagCompound()
            || !item.getTagCompound()
                .hasKey(KEY, 10))
            return null;
        return new BlueprintBatchPattern(item);
    }

    private static IAEItemStack[] readInputs(NBTTagCompound tag) {
        NBTTagList list = tag.getTagList("inputs", 10);
        IAEItemStack[] result = new IAEItemStack[list.tagCount()];
        for (int i = 0; i < result.length; i++) {
            ItemStack item = BlueprintState.readItem(list.getCompoundTagAt(i));
            if (item == null || item.stackSize <= 0) throw new IllegalArgumentException("Invalid blueprint material");
            result[i] = AEItemStack.create(item);
        }
        return result;
    }

    public static boolean isReceipt(appeng.api.storage.data.IAEStack<?> stack) {
        if (!(stack instanceof IAEItemStack item)) return false;
        ItemStack material = item.getItemStack();
        return material.getItem() == Items.paper && material.hasTagCompound()
            && !material.getTagCompound()
                .getString(RECEIPT)
                .isEmpty();
    }

    public static boolean ownedBy(appeng.api.storage.data.IAEStack<?> stack, UUID player) {
        return isReceipt(stack) && player.toString()
            .equals(
                ((IAEItemStack) stack).getItemStack()
                    .getTagCompound()
                    .getString("blueprintMaterialOwner"));
    }

    public List<ICraftingMedium> mediums(IGrid grid) {
        return Collections.singletonList(new ICraftingMedium() {

            @Override
            public boolean isBusy() {
                return false;
            }

            @Override
            public boolean pushPattern(ICraftingPatternDetails pattern, InventoryCrafting inventory) {
                if (!(inventory instanceof MEInventoryCrafting materials)) return false;
                ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
                for (ICraftingCPU raw : crafting.getCpus())
                    if (raw instanceof CraftingCPUCluster cpu && raw.getFinalMultiOutput() != null
                        && raw.getFinalMultiOutput()
                            .isSameType(outputs[0])) {
                                // AE already withdrew these inputs. Its normal completion/storeItems path returns
                                // them to ME and retains any overflow in the CPU while storage is full.
                                for (int i = 0; i < materials.getSizeInventory(); i++) {
                                    if (materials.getAEStackInSlot(i) != null) cpu.addStorage(
                                        materials.getAEStackInSlot(i)
                                            .copy());
                                }
                                return true;
                            }
                return false;
            }
        });
    }

    @Override
    public ItemStack getPattern() {
        return encoded.copy();
    }

    @Override
    public boolean isValidItemForSlot(int slot, ItemStack stack, World world) {
        return false;
    }

    @Override
    public boolean isCraftable() {
        return false;
    }

    @Override
    public IAEItemStack[] getInputs() {
        return inputs;
    }

    @Override
    public IAEItemStack[] getCondensedInputs() {
        return inputs;
    }

    @Override
    public IAEItemStack[] getOutputs() {
        return outputs;
    }

    @Override
    public IAEItemStack[] getCondensedOutputs() {
        return outputs;
    }

    @Override
    public boolean canSubstitute() {
        return false;
    }

    @Override
    public ItemStack getOutput(InventoryCrafting inventory, World world) {
        return null;
    }

    @Override
    public int getPriority() {
        return 0;
    }

    @Override
    public void setPriority(int priority) {}

    @Override
    public boolean equals(Object other) {
        return other instanceof BlueprintBatchPattern pattern && encoded.getTagCompound()
            .equals(pattern.encoded.getTagCompound());
    }

    @Override
    public int hashCode() {
        return encoded.getTagCompound()
            .hashCode();
    }
}
