package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import appeng.api.parts.IPart;
import appeng.api.parts.PartItemStack;
import appeng.container.ContainerNull;
import appeng.parts.AEBasePart;
import appeng.parts.CableBusStorage;
import appeng.util.SettingsFrom;

/**
 * Verify drop identity and configuration; inspect AE interception without initializing Forge's vanilla tool registry.
 */
public class WirelessBusDismantlingTest {

    private static final AtomicInteger IDS = new AtomicInteger(3800);
    private static final WirelessAEType[] TYPES = { WirelessAEType.STORAGE_BUS, WirelessAEType.IMPORT_BUS,
        WirelessAEType.EXPORT_BUS, WirelessAEType.FLUID_STORAGE_BUS, WirelessAEType.FLUID_EXPORT_BUS,
        WirelessAEType.INTERFACE_PART, WirelessAEType.DUAL_INTERFACE_PART, WirelessAEType.FLUID_IMPORT_BUS };

    @Test
    public void allThinDevicesReturnWirelessDeviceWithSettingsAndSeparateUpgrades() throws Exception {
        for (WirelessAEType type : TYPES) {
            BlockWirelessDevice block = new BlockWirelessDevice(type);
            ItemBlock item = new ItemBlock(block);
            int id = IDS.getAndIncrement();
            for (Object[] entry : new Object[][] { { Block.blockRegistry, block }, { Item.itemRegistry, item } }) {
                java.lang.reflect.Method register = entry[0].getClass()
                    .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
                register.setAccessible(true);
                register.invoke(entry[0], id, "factoryautomation_test:dismantling_" + id, entry[1]);
            }
            TileWirelessBus bus = new TileWirelessBus();
            RemovalPart part = allocate(RemovalPart.class);
            part.upgrade = new ItemStack(new Item());
            IPart[] parts = new IPart[6];
            parts[ForgeDirection.SOUTH.ordinal()] = part;
            Field sides = CableBusStorage.class.getDeclaredField("sides");
            sides.setAccessible(true);
            sides.set(bus.getCableBus(), parts);
            UUID owner = UUID.randomUUID(), network = UUID.randomUUID(), world = UUID.randomUUID();
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("factoryWirelessOwner", owner.toString());
            NBTTagCompound binding = new NBTTagCompound();
            binding.setString("network", network.toString());
            binding.setString("world", world.toString());
            binding.setString("boundBy", owner.toString());
            binding.setInteger("playerId", 29);
            tag.setTag("factoryWireless", binding);
            bus.readWireless(tag);

            // The real wireless block creates the device before the native part is removed.
            DropWorld dropWorld = allocate(DropWorld.class);
            dropWorld.tile = bus;
            List<ItemStack> devices = block.getDrops(dropWorld, 10, 64, 20, 0, 0);
            assertEquals(1, devices.size());
            ItemStack returned = devices.get(0);
            assertSame(item, returned.getItem());
            assertEquals(1, returned.stackSize);
            assertEquals(
                91,
                returned.getTagCompound()
                    .getInteger("priority"));
            assertEquals(
                "test filter",
                returned.getTagCompound()
                    .getString("filter"));
            assertEquals(
                owner.toString(),
                returned.getTagCompound()
                    .getString("factoryWirelessOwner"));
            assertFalse(
                returned.getTagCompound()
                    .hasKey("factoryWireless"));
            assertEquals(
                network,
                bus.wirelessState()
                    .binding()
                    .network());
            assertEquals(
                binding,
                bus.downloadSettings(SettingsFrom.MEMORY_CARD)
                    .getCompoundTag("factoryWireless"));
            List<ItemStack> upgrades = new ArrayList<>();
            bus.getDrops(null, 10, 64, 20, upgrades);
            assertEquals(1, upgrades.size());
            assertSame(part.upgrade, upgrades.get(0));
            assertEquals(1, part.dropCalls);
            assertFalse(
                returned.getTagCompound()
                    .hasKey("upgrades"));
            // Feed the actual dismantled device into the new recycling recipe.
            InventoryCrafting grid = new InventoryCrafting(new ContainerNull(), 2, 2);
            grid.setInventorySlotContents(2, returned);
            WirelessResetRecipe resetRecipe = new WirelessResetRecipe(new ItemStack(block), false);
            assertTrue(resetRecipe.matches(grid, null));
            ItemStack reset = resetRecipe.getCraftingResult(grid);
            assertSame(item, reset.getItem());
            assertFalse(reset.hasTagCompound());
            assertEquals(
                91,
                returned.getTagCompound()
                    .getInteger("priority"));
            assertSame(part.upgrade, upgrades.get(0));
        }
    }

    @Test
    public void aeWrenchHandlerCallsWholeDeviceTeardownInsteadOfPartRemoval() throws Exception {
        boolean[] calls = new boolean[2];
        inspect("mixin/MixinWirelessPartPlacement", new ClassVisitor(Opcodes.ASM5) {

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature,
                String[] exceptions) {
                if (!name.equals("factoryautomation$dismantleWirelessBus")) return null;
                assertTrue((access & Opcodes.ACC_STATIC) != 0);
                return new MethodVisitor(Opcodes.ASM5) {

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String called, String desc,
                        boolean isInterface) {
                        if (owner.equals("dev/gtnh/factoryautomation/ae/wireless/TileWirelessBus")
                            && called.equals("dismantle")) calls[0] = true;
                        if (called.equals("setReturnValue")) calls[1] = true;
                        assertNotEquals(
                            "The original native part may not be removed by this handler",
                            "removePart",
                            called);
                    }
                };
            }
        });
        assertTrue(calls[0]);
        assertTrue("The original AE wrench handler must be canceled", calls[1]);
    }

    @Test
    public void serverTeardownRetainsProtectionChecksAndDropsOnlyAfterSuccessfulRemoval() throws Exception {
        List<String> calls = new ArrayList<>();
        inspect("ae/wireless/BlockWirelessDevice", new ClassVisitor(Opcodes.ASM5) {

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature,
                String[] exceptions) {
                if (!name.equals("dismantle")) return null;
                return new MethodVisitor(Opcodes.ASM5) {

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String called, String desc,
                        boolean isInterface) {
                        calls.add(called);
                    }
                };
            }
        });
        for (String call : new String[] { "post", "isCanceled", "canMineBlock", "getDrops", "setBlockToAir",
            "addItemStackToInventory", "entityDropItem" }) assertTrue(call, calls.contains(call));
        assertTrue(calls.indexOf("getDrops") < calls.indexOf("setBlockToAir"));
        assertTrue(calls.indexOf("setBlockToAir") < calls.indexOf("addItemStackToInventory"));
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field unsafe = allocator.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return type.cast(
            allocator.getMethod("allocateInstance", Class.class)
                .invoke(unsafe.get(null), type));
    }

    private static void inspect(String name, ClassVisitor visitor) throws Exception {
        try (InputStream stream = WirelessBusDismantlingTest.class
            .getResourceAsStream("/dev/gtnh/factoryautomation/" + name + ".class")) {
            assertNotNull(stream);
            new ClassReader(stream).accept(visitor, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
    }

    private static final class RemovalPart extends AEBasePart {

        private ItemStack upgrade;
        private int dropCalls;

        private RemovalPart() {
            super(null);
        }

        @Override
        public ItemStack getItemStack(PartItemStack type) {
            throw new AssertionError("Wireless dismantling must not return the hosted native item");
        }

        @Override
        public NBTTagCompound downloadSettings(SettingsFrom from) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("priority", 91);
            tag.setString("filter", "test filter");
            return tag;
        }

        @Override
        public void getDrops(List<ItemStack> drops, boolean wrenched) {
            dropCalls++;
            drops.add(upgrade);
        }
    }

    private static final class DropWorld extends World {

        private TileEntity tile;

        private DropWorld() {
            super(
                (ISaveHandler) null,
                "test",
                new WorldProviderSurface(),
                new WorldSettings(0, WorldSettings.GameType.SURVIVAL, false, false, WorldType.DEFAULT),
                new Profiler());
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return tile;
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected int func_152379_p() {
            return 0;
        }

        @Override
        public Entity getEntityByID(int id) {
            return null;
        }
    }
}
