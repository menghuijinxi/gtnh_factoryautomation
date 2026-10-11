package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.ISaveHandler;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventBus;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.gui.ContainerBlueprint;
import dev.gtnh.factoryautomation.item.MachineBlueprintItem;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** Exercise the actual placement transaction against a bounded in-memory world, including native inventories. */
public class BlueprintPlacementTest {

    private static Loader previousLoader;
    private static EventBus previousBus;
    private static Item previousDiamond;
    private static final Map<String, Object> seededBlocks = new HashMap<>();
    private static TestBlock casing;
    private static TestBlock other;
    private static TestBlock chest;
    private static int nextId = 3900;

    @BeforeClass
    public static void setup() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
        if (Blocks.air == null) {
            TestBlock air = register("minecraft:air", new TestBlock(Material.air, false), 0);
            setStatic(Blocks.class, "air", air);
        }
        casing = register("blueprint_test:casing", new TestBlock(Material.wood, false), nextId++);
        other = register("blueprint_test:other", new TestBlock(Material.wood, false), nextId++);
        chest = register("blueprint_test:chest", new TestBlock(Material.wood, true), nextId++);
        // Forge's native BreakEvent initializes vanilla tool sets. Seed their block references without a game
        // bootstrap.
        for (Field vanilla : Blocks.class.getDeclaredFields()) {
            if (vanilla.getType() == Block.class && vanilla.get(null) == null) {
                seededBlocks.put(vanilla.getName(), null);
                setStatic(Blocks.class, vanilla.getName(), casing);
            }
        }
        for (Class<?> tool : new Class<?>[] { net.minecraft.item.ItemPickaxe.class, net.minecraft.item.ItemSpade.class,
            net.minecraft.item.ItemAxe.class }) {
            for (Field member : tool.getDeclaredFields()) if (java.util.Set.class.isAssignableFrom(member.getType())) {
                member.setAccessible(true);
                ((java.util.Set<?>) member.get(null)).remove(null);
            }
        }
        Field loaderField = field(Loader.class, "instance");
        previousLoader = (Loader) loaderField.get(null);
        Loader loader = allocate(Loader.class);
        field(Loader.class, "namedMods").set(loader, Collections.emptyMap());
        loaderField.set(null, loader);
        Field bus = field(FMLCommonHandler.class, "eventBus");
        previousBus = (EventBus) bus.get(FMLCommonHandler.instance());
        bus.set(FMLCommonHandler.instance(), new EventBus() {

            @Override
            public void register(Object target) {}
        });
        previousDiamond = Items.diamond;
        setDiamond(previousDiamond == null ? new Item() : previousDiamond);
    }

    @AfterClass
    public static void cleanup() throws Exception {
        field(Loader.class, "instance").set(null, previousLoader);
        field(FMLCommonHandler.class, "eventBus").set(FMLCommonHandler.instance(), previousBus);
        setDiamond(previousDiamond);
        for (Map.Entry<String, Object> entry : seededBlocks.entrySet())
            setStatic(Blocks.class, entry.getKey(), entry.getValue());
    }

    @Test
    public void regionCapturesInclusiveAirAndAttachedChestWithoutRemovingItsContents() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos first = new BlockPos(3, 64, 2), last = new BlockPos(1, 65, 2);
        fixture.world.setBlock(1, 64, 2, casing, 0, 2);
        fixture.world.setBlock(3, 65, 2, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(3, 65, 2);
        inventory.setInventorySlotContents(1, ToolBagTestItems.ordinary(4));
        BlueprintData data = BlueprintCapture.region(fixture.player, first, last);
        assertEquals(6, data.cells.size());
        assertFalse(data.machineCapture);
        assertEquals(4, inventory.getStackInSlot(1).stackSize);
        assertEquals(
            4,
            data.cells.stream()
                .filter(BlueprintData.Cell::air)
                .count());
        assertEquals(new BlockPos(-2, 0, 0), data.cells.get(0).relative);
    }

    @Test
    public void missingMaterialsAndChangedConfirmationNeverModifyTheWorld() throws Exception {
        Fixture fixture = new Fixture();
        BlueprintData data = data(cell(casing, 0), cell(casing, 1));
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 1));
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0);
        plan.query(fixture.player);
        assertFalse(plan.bill.sufficient());
        assertThrows(IllegalArgumentException.class, () -> BlueprintPlacement.execute(fixture.player, plan));
        assertTrue(fixture.world.blocks.isEmpty());
        fixture.world.setBlock(1, 64, 0, other, 0, 2);
        assertThrows(IllegalArgumentException.class, () -> BlueprintPlacement.execute(fixture.player, plan));
        assertSame(other, fixture.world.getBlock(1, 64, 0));
        assertEquals(1, fixture.player.inventory.getStackInSlot(0).stackSize);
    }

    @Test
    public void creativePlacesWithoutAnyMaterialsAndReturnsReplacedBlocks() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = true;
        fixture.world.setBlock(0, 64, 0, other, 0, 2);
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data(cell(casing, 0)), new BlockPos(0, 64, 0), 0);
        BlueprintPlacement.execute(fixture.player, plan);
        assertSame(casing, fixture.world.getBlock(0, 64, 0));
        assertEquals(1, count(fixture.player, Item.getItemFromBlock(other)));
        assertFalse(BlueprintPlacement.active());
        assertFalse(fixture.world.captureBlockSnapshots);
    }

    @Test
    public void confirmationKeepsFacingAndPlacementAfterPlayerTurns() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = true;
        MachineBlueprintItem previousTool = FactoryAutomation.blueprintTool;
        try {
            FactoryAutomation.blueprintTool = ToolBagTestItems.register(new MachineBlueprintItem());
            ItemStack tool = new ItemStack(FactoryAutomation.blueprintTool);
            BlueprintTool.save(
                tool,
                new BlueprintData(
                    "test",
                    Arrays.asList(cell(casing, 0), cell(casing, -1), cell(casing, -2)),
                    false,
                    5));
            fixture.player.inventory.setInventorySlotContents(0, tool);
            fixture.player.rotationYaw = 0;
            BlockPos origin = new BlockPos(0, 64, 0);
            ContainerBlueprint confirmation = new ContainerBlueprint(false, fixture.player, origin);
            for (int tick = 0; tick < 20; tick++) confirmation.detectAndSendChanges();
            assertTrue(confirmation.summary.getBoolean("ready"));
            assertEquals(3, confirmation.summary.getInteger("rotation"));

            fixture.player.rotationYaw = 90;
            for (int tick = 0; tick < 20; tick++) confirmation.detectAndSendChanges();
            assertTrue(confirmation.summary.getBoolean("ready"));
            assertEquals(3, confirmation.summary.getInteger("rotation"));
            assertEquals(0, BlueprintTool.projectionRotation(fixture.player, tool, BlueprintTool.read(tool)));

            BlueprintPlacement.execute(
                fixture.player,
                new BlueprintPlan(
                    fixture.player,
                    BlueprintTool.read(tool),
                    origin,
                    confirmation.summary.getInteger("rotation")));
            assertSame(casing, fixture.world.getBlock(-1, 64, -1));
            assertSame(casing, fixture.world.getBlock(-1, 64, 0));
            assertSame(casing, fixture.world.getBlock(-1, 64, 1));
            assertSame(Blocks.air, fixture.world.getBlock(0, 64, 0));
        } finally {
            FactoryAutomation.blueprintTool = previousTool;
        }
    }

    @Test
    public void rectangularBlueprintActuallyPlacesAroundItsCenterInsteadOfItsCaptureCorner() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = true;
        ArrayList<BlueprintData.Cell> cells = new ArrayList<>();
        for (BlockPos p : BlueprintGeometry.region(new BlockPos(0, 0, 0), new BlockPos(2, 0, 4))) {
            Block block = p.equals(new BlockPos(0, 0, 0)) ? other : casing;
            cells.add(
                new BlueprintData.Cell(
                    p,
                    Block.blockRegistry.getNameForObject(block),
                    0,
                    new ItemStack(Item.getItemFromBlock(block)),
                    new NBTTagCompound()));
        }
        BlueprintData data = BlueprintData.decode(new BlueprintData("rectangle", cells).encode());
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 1);
        assertEquals(15, plan.added);
        assertEquals(new BlockPos(3, 64, 1), plan.changes.get(0).position);
        BlueprintPlacement.execute(fixture.player, plan);
        for (int x = -1; x <= 3; x++) for (int z = 1; z <= 3; z++)
            assertSame(x == 3 && z == 1 ? other : casing, fixture.world.getBlock(x, 64, z));
        assertSame(Blocks.air, fixture.world.getBlock(0, 64, 0));
        assertSame(Blocks.air, fixture.world.getBlock(4, 64, 2));
        assertSame(Blocks.air, fixture.world.getBlock(0, 64, 4));
    }

    @Test
    public void failingSecondPlacementRestoresFirstBlockAndRefundsAllPaidMaterials() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 2));
        fixture.world.setBlock(0, 64, 0, other, 0, 2);
        fixture.world.fail = new BlockPos(1, 64, 0);
        fixture.world.failBlock = casing;
        BlueprintPlan plan = new BlueprintPlan(
            fixture.player,
            data(cell(casing, 0), cell(casing, 1)),
            new BlockPos(0, 64, 0),
            0);
        assertThrows(IllegalArgumentException.class, () -> BlueprintPlacement.execute(fixture.player, plan));
        assertSame(other, fixture.world.getBlock(0, 64, 0));
        assertSame(Blocks.air, fixture.world.getBlock(1, 64, 0));
        assertEquals(2, count(fixture.player, Item.getItemFromBlock(casing)));
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(other)));
        assertFalse(BlueprintPlacement.active());
        assertFalse(fixture.world.captureBlockSnapshots);
    }

    @Test
    public void sameChestCreditsExistingItemsAndRestoresBlueprintSlotCounts() throws Exception {
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        ItemStack lens = ToolBagTestItems.ordinary(8);
        inventory.setInventorySlotContents(2, lens.copy());
        BlueprintData.Cell captured = BlueprintState
            .capture(fixture.world, new BlockPos(0, 64, 0), new BlockPos(0, 64, 0), fixture.player);
        inventory.setInventorySlotContents(2, new ItemStack(lens.getItem(), 3));
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(lens.getItem(), 5));
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data(captured), new BlockPos(0, 64, 0), 0);
        assertEquals(1, plan.kept);
        assertEquals(5, plan.bill.entries.get(0).required);
        BlueprintPlacement.execute(fixture.player, plan);
        assertSame(inventory, fixture.world.getTileEntity(0, 64, 0));
        assertEquals(8, inventory.getStackInSlot(2).stackSize);
        assertEquals(0, count(fixture.player, lens.getItem()));
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(chest)));
    }

    private static int count(EntityPlayerMP player, Item item) {
        int count = 0;
        for (ItemStack stack : player.inventory.mainInventory)
            if (stack != null && stack.getItem() == item) count += stack.stackSize;
        return count;
    }

    @Test
    public void failureRestoresOriginalChestInventoryInsteadOfRefundingPlannedExcessTwice() throws Exception {
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        ItemStack lens = ToolBagTestItems.ordinary(8);
        inventory.setInventorySlotContents(2, lens.copy());
        BlueprintData.Cell saved = BlueprintState
            .capture(fixture.world, new BlockPos(0, 64, 0), new BlockPos(0, 64, 0), fixture.player);
        inventory.setInventorySlotContents(2, new ItemStack(lens.getItem(), 12));
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 1));
        fixture.world.fail = new BlockPos(1, 64, 0);
        fixture.world.failBlock = casing;
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data(saved, cell(casing, 1)), new BlockPos(0, 64, 0), 0);
        assertEquals(4, plan.returns.entries.get(0).required);
        assertThrows(IllegalArgumentException.class, () -> BlueprintPlacement.execute(fixture.player, plan));
        assertEquals(12, ((TileEntityChest) fixture.world.getTileEntity(0, 64, 0)).getStackInSlot(2).stackSize);
        assertEquals(0, count(fixture.player, lens.getItem()));
        assertEquals(1, count(fixture.player, Item.getItemFromBlock(casing)));
    }

    private static BlueprintData data(BlueprintData.Cell... cells) {
        return new BlueprintData("test", Arrays.asList(cells));
    }

    private static BlueprintData.Cell cell(Block block, int x) {
        return new BlueprintData.Cell(
            new BlockPos(x, 0, 0),
            Block.blockRegistry.getNameForObject(block),
            0,
            new ItemStack(Item.getItemFromBlock(block)),
            new NBTTagCompound());
    }

    private static TestBlock register(String name, TestBlock block, int id) throws Exception {
        for (Object[] entry : new Object[][] { { Block.blockRegistry, block },
            { Item.itemRegistry, new ItemBlock(block) } }) {
            Method method = entry[0].getClass()
                .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            method.setAccessible(true);
            method.invoke(entry[0], id, name, entry[1]);
        }
        return block;
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field(unsafe, "theUnsafe").get(null), type));
    }

    private static void setDiamond(Item value) throws Exception {
        setStatic(Items.class, "diamond", value);
    }

    private static void setStatic(Class<?> type, String name, Object value) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Object allocator = field(unsafe, "theUnsafe").get(null);
        Field target = type.getDeclaredField(name);
        Object base = unsafe.getMethod("staticFieldBase", Field.class)
            .invoke(allocator, target);
        long offset = (Long) unsafe.getMethod("staticFieldOffset", Field.class)
            .invoke(allocator, target);
        unsafe.getMethod("putObject", Object.class, long.class, Object.class)
            .invoke(allocator, base, offset, value);
    }

    private static final class Fixture {

        final TestWorld world;
        final EntityPlayerMP player;

        Fixture() throws Exception {
            world = allocate(TestWorld.class);
            world.blocks = new HashMap<>();
            world.metadata = new HashMap<>();
            world.tiles = new HashMap<>();
            world.capturedBlockSnapshots = new ArrayList<>();
            field(World.class, "provider").set(world, new WorldProviderSurface());
            player = ToolBagTestItems.player();
            player.worldObj = world;
        }
    }

    private static final class TestBlock extends Block {

        private final boolean inventory;

        TestBlock(Material material, boolean inventory) {
            super(material);
            this.inventory = inventory;
            setHardness(1);
        }

        @Override
        public boolean canSilkHarvest(World world, EntityPlayer player, int x, int y, int z, int meta) {
            return false;
        }

        @Override
        public boolean hasTileEntity(int meta) {
            return inventory;
        }

        @Override
        public TileEntity createTileEntity(World world, int meta) {
            return inventory ? new TileEntityChest() : null;
        }
    }

    private static final class TestWorld extends World {

        Map<BlockPos, Block> blocks;
        Map<BlockPos, Integer> metadata;
        Map<BlockPos, TileEntity> tiles;
        BlockPos fail;
        Block failBlock;

        TestWorld() {
            super(
                (ISaveHandler) null,
                "test",
                new WorldProviderSurface(),
                new WorldSettings(0, WorldSettings.GameType.SURVIVAL, false, false, WorldType.DEFAULT),
                new Profiler());
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            return blocks.getOrDefault(new BlockPos(x, y, z), Blocks.air);
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            return metadata.getOrDefault(new BlockPos(x, y, z), 0);
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return tiles.get(new BlockPos(x, y, z));
        }

        @Override
        public void removeTileEntity(int x, int y, int z) {
            tiles.remove(new BlockPos(x, y, z));
        }

        @Override
        public void setTileEntity(int x, int y, int z, TileEntity tile) {
            tile.xCoord = x;
            tile.yCoord = y;
            tile.zCoord = z;
            tile.setWorldObj(this);
            tiles.put(new BlockPos(x, y, z), tile);
        }

        @Override
        public boolean blockExists(int x, int y, int z) {
            return y >= 0 && y < 256;
        }

        @Override
        public int getHeight() {
            return 256;
        }

        @Override
        public boolean canMineBlock(EntityPlayer player, int x, int y, int z) {
            return true;
        }

        @Override
        public boolean setBlock(int x, int y, int z, Block block, int meta, int flags) {
            BlockPos p = new BlockPos(x, y, z);
            if (p.equals(fail) && block == failBlock) return false;
            blocks.put(p, block);
            metadata.put(p, meta);
            TileEntity tile = block.createTileEntity(this, meta);
            if (tile != null) setTileEntity(x, y, z, tile);
            return true;
        }

        @Override
        public boolean setBlockMetadataWithNotify(int x, int y, int z, int meta, int flags) {
            metadata.put(new BlockPos(x, y, z), meta);
            return true;
        }

        @Override
        public void markBlockForUpdate(int x, int y, int z) {}

        @Override
        public void func_147453_f(int x, int y, int z, Block block) {}

        @Override
        public void notifyBlocksOfNeighborChange(int x, int y, int z, Block block) {}

        @Override
        public void markTileEntityChunkModified(int x, int y, int z, TileEntity tile) {}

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
