package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.Test;

import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class WirelessResetRecipeTest {

    private static final AtomicInteger IDS = new AtomicInteger(4800);

    @Test
    public void everyAeDeviceAndAccessPointResetsInBothCraftingGrids() throws ReflectiveOperationException {
        for (WirelessAEType type : WirelessAEType.values()) {
            verifyCleanReset(new ItemStack(register(new BlockWirelessDevice(type))));
        }
        verifyCleanReset(new ItemStack(register(new BlockNetworkAccessPoint())));
    }

    @Test
    public void gtVariantsKeepTheirExactMetaIdAndClearBindingAndCosmeticSettings() {
        Item machines = ToolBagTestItems.register(new Item().setHasSubtypes(true));
        for (int id = 31900; id < 31908; id++) {
            ItemStack device = new ItemStack(machines, 1, id);
            WirelessResetRecipe recipe = new WirelessResetRecipe(device, true);
            InventoryCrafting grid = grid(2);
            ItemStack configured = configured(device);
            grid.setInventorySlotContents(3, configured);
            assertTrue(recipe.matches(grid, null));
            ItemStack reset = recipe.getCraftingResult(grid);
            assertEquals(id, reset.getItemDamage());
            assertSame(machines, reset.getItem());
            assertFalse(reset.hasTagCompound());
            assertUnbound(reset);
            grid.setInventorySlotContents(3, new ItemStack(machines, 1, id + 1));
            assertFalse("Another GT variant must not reset into this one", recipe.matches(grid, null));
        }
    }

    @Test
    public void gtInstalledAttachmentsSurviveAndOutputDoesNotShareTheirNbt() {
        ItemStack device = ToolBagTestItems.ordinary(1);
        WirelessResetRecipe recipe = new WirelessResetRecipe(device, true);
        ItemStack configured = configured(device);
        NBTTagCompound tag = configured.getTagCompound();
        NBTTagCompound cover = new NBTTagCompound();
        cover.setString("id", "gregtech:cover");
        cover.setInteger("priority", 19);
        NBTTagList covers = new NBTTagList();
        covers.appendTag(cover);
        tag.setTag("gt.covers", covers);
        tag.setBoolean("mLockUpgrade", true);
        tag.setByte("mOtherUpgrades", (byte) 2);
        tag.setLong("baseCapacity", 64000);
        InventoryCrafting grid = grid(3);
        grid.setInventorySlotContents(5, configured);

        ItemStack reset = recipe.getCraftingResult(grid);
        NBTTagCompound kept = reset.getTagCompound();
        assertEquals(
            4,
            kept.func_150296_c()
                .size());
        assertEquals(covers, kept.getTagList("gt.covers", 10));
        assertTrue(kept.getBoolean("mLockUpgrade"));
        assertEquals(2, kept.getByte("mOtherUpgrades"));
        assertEquals(64000, kept.getLong("baseCapacity"));
        assertUnbound(reset);
        kept.getTagList("gt.covers", 10)
            .getCompoundTagAt(0)
            .setInteger("priority", 7);
        assertEquals(
            19,
            covers.getCompoundTagAt(0)
                .getInteger("priority"));
        assertEquals(
            19,
            recipe.getCraftingResult(grid)
                .getTagCompound()
                .getTagList("gt.covers", 10)
                .getCompoundTagAt(0)
                .getInteger("priority"));
        assertFalse(
            recipe.getRecipeOutput()
                .hasTagCompound());
        assertTrue(
            configured.getTagCompound()
                .hasKey("factoryWireless"));
        assertEquals(64, configured.stackSize);
    }

    @Test
    public void onlyOneOccupiedSlotMatchesWithoutConsumingOrMutatingInputsDuringPreview() {
        ItemStack device = ToolBagTestItems.ordinary(1);
        WirelessResetRecipe recipe = new WirelessResetRecipe(device, false);
        for (int size : new int[] { 2, 3 }) {
            InventoryCrafting grid = grid(size);
            assertFalse(recipe.matches(grid, null));
            ItemStack configured = configured(device);
            NBTTagCompound original = (NBTTagCompound) configured.getTagCompound()
                .copy();
            grid.setInventorySlotContents(0, configured);
            assertTrue(recipe.matches(grid, null));
            ItemStack result = recipe.getCraftingResult(grid);
            assertEquals(1, result.stackSize);
            result.setStackDisplayName("Changed result");
            assertEquals(original, configured.getTagCompound());
            assertEquals(64, configured.stackSize);
            assertFalse(
                recipe.getCraftingResult(grid)
                    .hasTagCompound());
            grid.setInventorySlotContents(1, device.copy());
            assertFalse(recipe.matches(grid, null));
            grid.setInventorySlotContents(1, ToolBagTestItems.ordinary(1));
            assertFalse(recipe.matches(grid, null));
        }
    }

    private static void verifyCleanReset(ItemStack device) {
        WirelessResetRecipe recipe = new WirelessResetRecipe(device, false);
        for (int size : new int[] { 2, 3 }) {
            InventoryCrafting grid = grid(size);
            for (int slot = 0; slot < grid.getSizeInventory(); slot++) {
                ItemStack configured = configured(device);
                grid.setInventorySlotContents(slot, configured);
                assertTrue(recipe.matches(grid, null));
                ItemStack reset = recipe.getCraftingResult(grid);
                assertSame(device.getItem(), reset.getItem());
                assertEquals(device.getItemDamage(), reset.getItemDamage());
                assertEquals(1, reset.stackSize);
                assertFalse(reset.hasTagCompound());
                assertUnbound(reset);
                assertTrue(ItemStack.areItemStacksEqual(device, reset));
                assertEquals(64, configured.stackSize);
                assertTrue(configured.hasTagCompound());
                grid.setInventorySlotContents(slot, null);
            }
        }
    }

    private static ItemStack configured(ItemStack device) {
        ItemStack stack = device.copy();
        stack.stackSize = 64;
        stack.setStackDisplayName("旧网络设备");
        NBTTagCompound tag = stack.getTagCompound();
        NBTTagCompound binding = new NBTTagCompound();
        binding.setString(
            "network",
            UUID.randomUUID()
                .toString());
        binding.setString(
            "world",
            UUID.randomUUID()
                .toString());
        binding.setString(
            "boundBy",
            UUID.randomUUID()
                .toString());
        binding.setInteger("playerId", 42);
        tag.setTag("factoryWireless", binding);
        tag.setString(
            "factoryWirelessOwner",
            UUID.randomUUID()
                .toString());
        tag.setInteger("factoryAccessColor", 3);
        tag.setByte("mColor", (byte) 4);
        tag.setInteger("priority", 99);
        tag.setTag("config", new NBTTagCompound());
        return stack;
    }

    private static void assertUnbound(ItemStack stack) {
        WirelessBinding binding = new WirelessBinding(null);
        binding.load(stack.hasTagCompound() ? stack.getTagCompound() : new NBTTagCompound());
        assertNull(binding.network());
        assertNull(binding.world());
        assertEquals("unbound", binding.status());
    }

    private static InventoryCrafting grid(int size) {
        return new InventoryCrafting(new Container() {

            @Override
            public boolean canInteractWith(EntityPlayer player) {
                return true;
            }
        }, size, size);
    }

    private static Block register(Block block) throws ReflectiveOperationException {
        int id = IDS.getAndIncrement();
        for (Object[] entry : new Object[][] { { Block.blockRegistry, block },
            { Item.itemRegistry, new ItemBlock(block) } }) {
            Method register = entry[0].getClass()
                .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(entry[0], id, "factoryautomation_test:wireless_reset_" + id, entry[1]);
        }
        return block;
    }
}
