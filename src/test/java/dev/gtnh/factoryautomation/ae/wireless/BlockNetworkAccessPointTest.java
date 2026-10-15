package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemDye;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.world.BlockEvent;

import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.implementations.items.IAEWrench;
import appeng.api.networking.IGridNode;
import appeng.api.util.AEColor;
import appeng.me.helpers.AENetworkProxy;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.EventBus;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.IEventListener;
import cpw.mods.fml.common.eventhandler.ListenerList;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import gregtech.common.tools.ToolWrench;

public class BlockNetworkAccessPointTest {

    private static final UUID OWNER = UUID.randomUUID();

    @BeforeClass
    public static void registerTestTile() throws Exception {
        TileEntity.addMapping(TileNetworkAccessPoint.class, "factoryautomation_test_access_point");
        ToolBagTestItems.initializeVanillaHelper();
        // Forge initializes vanilla tool sets on the first BreakEvent, without a game bootstrap here.
        Map<Field, Object> seeded = new HashMap<>();
        Block placeholder = new Block(Material.rock) {};
        try {
            for (Field field : Blocks.class.getDeclaredFields()) {
                if (field.getType() == Block.class && field.get(null) == null) {
                    seeded.put(field, null);
                    setStatic(field, placeholder);
                }
            }
            for (Class<?> tool : new Class<?>[] { net.minecraft.item.ItemPickaxe.class,
                net.minecraft.item.ItemSpade.class, net.minecraft.item.ItemAxe.class }) {
                for (Field field : tool.getDeclaredFields())
                    if (java.util.Set.class.isAssignableFrom(field.getType())) {
                        field.setAccessible(true);
                        ((java.util.Set<?>) field.get(null)).remove(null);
                    }
            }
            Class.forName("net.minecraftforge.common.ForgeHooks");
        } finally {
            for (Map.Entry<Field, Object> entry : seeded.entrySet()) setStatic(entry.getKey(), entry.getValue());
        }
        Field loaderInstance = Loader.class.getDeclaredField("instance");
        loaderInstance.setAccessible(true);
        Object previousLoader = loaderInstance.get(null);
        Loader loader = allocate(Loader.class);
        Field namedMods = Loader.class.getDeclaredField("namedMods");
        namedMods.setAccessible(true);
        namedMods.set(loader, Collections.emptyMap());
        try {
            loaderInstance.set(null, loader);
            Class.forName("appeng.util.Platform");
            Class.forName("cpw.mods.fml.common.FMLCommonHandler");
        } finally {
            loaderInstance.set(null, previousLoader);
        }
    }

    @Test
    public void sneakingWrenchRemovesImmediatelyAndDropsOneColoredUnboundPoint() throws Exception {
        BlockNetworkAccessPoint previous = WirelessContent.accessPoint;
        BlockNetworkAccessPoint block = new BlockNetworkAccessPoint();
        ItemBlock item = ToolBagTestItems.register(new ItemBlock(block));
        java.lang.reflect.Method register = Block.blockRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Block.blockRegistry, Item.getIdFromItem(item), "factoryautomation_test:wrench_point", block);
        String previousThreadName = Thread.currentThread()
            .getName();
        for (boolean creative : new boolean[] { false, true }) {
            try {
                Thread.currentThread()
                    .setName("Server thread");
                WirelessContent.accessPoint = block;
                RemovalWorld world = new RemovalWorld(false);
                world.point = isolatedPoint();
                NBTTagCompound tag = new NBTTagCompound();
                tag.setInteger("factoryAccessColor", AEColor.Blue.ordinal());
                tag.setString(
                    "network",
                    UUID.randomUUID()
                        .toString());
                world.point.readFromNBT(tag);
                RemovalPlayer player = (RemovalPlayer) player(world, creative);
                player.sneaking = true;
                player.inventory.setInventorySlotContents(0, new ItemStack(new Wrench()));
                assertTrue(block.onBlockActivated(world, 10, 64, 20, player, 1, 0, 0, 0));
                assertEquals(1, world.removals);
                assertArrayEquals(new int[] { 10, 64, 20 }, world.removedPosition);
                assertEquals(0, player.guiOpens);
                assertEquals(1, world.drops.size());
                ItemStack drop = world.drops.get(0);
                assertSame(item, drop.getItem());
                assertEquals(1, drop.stackSize);
                assertEquals(
                    AEColor.Blue.ordinal(),
                    drop.getTagCompound()
                        .getInteger("factoryAccessColor"));
                assertFalse(
                    drop.getTagCompound()
                        .hasKey("factoryWireless"));
            } finally {
                WirelessContent.accessPoint = previous;
                Thread.currentThread()
                    .setName(previousThreadName);
            }
        }
    }

    @Test
    public void wrenchRespectsClientAndFailedRemovalAndOrdinaryRightClickOpensGui() throws Exception {
        for (int scenario = 0; scenario < 4; scenario++) {
            RemovalWorld world = new RemovalWorld(scenario == 0);
            world.point = isolatedPoint();
            world.result = false;
            world.canMine = scenario != 1;
            RemovalPlayer player = (RemovalPlayer) player(world, false);
            player.sneaking = scenario != 3;
            player.inventory.setInventorySlotContents(0, new ItemStack(new Wrench()));
            assertTrue(new BlockNetworkAccessPoint().onBlockActivated(world, 0, 64, 0, player, 1, 0, 0, 0));
            assertEquals(scenario == 2 ? 1 : 0, world.removals);
            assertEquals(scenario == 3 ? 1 : 0, player.guiOpens);
            assertTrue(world.drops.isEmpty());
        }
    }

    @Test
    public void cancelledBreakEventPreventsWrenchRemoval() throws Exception {
        RemovalWorld world = new RemovalWorld(false);
        world.point = isolatedPoint();
        RemovalPlayer player = (RemovalPlayer) player(world, false);
        player.sneaking = true;
        player.inventory.setInventorySlotContents(0, new ItemStack(new Wrench()));
        Field busId = EventBus.class.getDeclaredField("busID");
        busId.setAccessible(true);
        int id = busId.getInt(MinecraftForge.EVENT_BUS);
        // The headless JVM does not run Forge's transformer that makes @Cancelable events cancelable.
        Field cancelled = Event.class.getDeclaredField("isCanceled");
        cancelled.setAccessible(true);
        IEventListener cancel = event -> {
            if (event instanceof BlockEvent.BreakEvent broken && broken.world == world) {
                try {
                    cancelled.setBoolean(event, true);
                } catch (IllegalAccessException exception) {
                    throw new AssertionError(exception);
                }
            }
        };
        new BlockEvent.BreakEvent(0, 64, 0, world, new BlockNetworkAccessPoint(), 0, player).getListenerList()
            .register(id, EventPriority.HIGHEST, cancel);
        try {
            assertTrue(new BlockNetworkAccessPoint().onBlockActivated(world, 0, 64, 0, player, 1, 0, 0, 0));
            assertEquals(0, world.removals);
            assertTrue(world.drops.isEmpty());
            assertEquals(0, player.guiOpens);
        } finally {
            ListenerList.unregisterAll(id, cancel);
        }
    }

    @Test
    public void gregTechWrenchCanMineAccessPointAndForgeAllowsWrenchHarvesting() throws Exception {
        BlockNetworkAccessPoint block = new BlockNetworkAccessPoint();
        EntityPlayer player = player(new RemovalWorld(false), false);
        player.inventory.setInventorySlotContents(0, new ItemStack(new Wrench()));
        assertTrue(new ToolWrench().isMinableBlock(block, 0));
        assertTrue(block.canHarvestBlock(player, 0));
    }

    @Test
    public void allColorsSurviveSaveDropAndClientSyncWithoutSendingOwnerOrNetwork() {
        for (AEColor color : AEColor.values()) {
            TileNetworkAccessPoint point = new TileNetworkAccessPoint();
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("factoryAccessColor", color.ordinal());
            tag.setString("owner", OWNER.toString());
            UUID network = UUID.randomUUID();
            tag.setString("network", network.toString());
            tag.setString(
                "world",
                UUID.randomUUID()
                    .toString());
            point.readFromNBT(tag);
            assertEquals(color, point.getColor());
            assertEquals(
                color,
                point.getProxy()
                    .getColor());
            NBTTagCompound saved = new NBTTagCompound();
            point.writeToNBT(saved);
            TileNetworkAccessPoint loaded = new TileNetworkAccessPoint();
            loaded.readFromNBT(saved);
            assertEquals(color, loaded.getColor());
            assertEquals(network, loaded.network());
            assertFalse(
                point.drop()
                    .getTagCompound()
                    .hasKey("factoryWireless"));
            assertEquals(network, point.network());
            assertEquals(
                color.ordinal(),
                point.drop()
                    .getTagCompound()
                    .getInteger("factoryAccessColor"));
            S35PacketUpdateTileEntity packet = (S35PacketUpdateTileEntity) point.getDescriptionPacket();
            assertFalse(
                packet.func_148857_g()
                    .hasKey("owner"));
            assertFalse(
                packet.func_148857_g()
                    .hasKey("network"));
            TileNetworkAccessPoint client = new TileNetworkAccessPoint();
            client.setWorldObj(new RemovalWorld(true));
            client.onDataPacket(null, packet);
            assertEquals(color, client.getColor());
        }
    }

    @Test
    public void legacyAndInvalidColorTagsUseTransparentColor() {
        TileNetworkAccessPoint point = new TileNetworkAccessPoint();
        for (int value : new int[] { -1, 17, Integer.MAX_VALUE }) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("factoryAccessColor", value);
            point.readFromNBT(tag);
            assertEquals(AEColor.Transparent, point.getColor());
        }
        point.readFromNBT(new NBTTagCompound());
        assertEquals(AEColor.Transparent, point.getColor());
    }

    @Test
    public void dyeChangesColorAndConsumesOnlySuccessfulSurvivalUses() throws ReflectiveOperationException {
        for (boolean creative : new boolean[] { false, true }) {
            RemovalWorld world = new RemovalWorld(false);
            world.point = isolatedPoint();
            world.point.setWorldObj(world);
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("owner", OWNER.toString());
            world.point.readFromNBT(tag);
            EntityPlayer player = player(world, creative);
            ItemStack dye = new ItemStack(new ItemDye(), 3, 1); // Red dye -> AE red, not orange.
            player.inventory.setInventorySlotContents(0, dye);
            BlockNetworkAccessPoint block = new BlockNetworkAccessPoint();
            assertTrue(block.onBlockActivated(world, 0, 64, 0, player, 1, 0, 0, 0));
            assertEquals(AEColor.Red, world.point.getColor());
            assertEquals(creative ? 3 : 2, dye.stackSize);
            block.onBlockActivated(world, 0, 64, 0, player, 1, 0, 0, 0);
            assertEquals(creative ? 3 : 2, dye.stackSize);
            assertTrue(world.point.recolourBlock(ForgeDirection.UP, AEColor.Transparent, player));
            assertEquals(
                AEColor.Transparent,
                world.point.getProxy()
                    .getColor());
            assertTrue(block.recolourBlock(world, 0, 64, 0, ForgeDirection.UP, AEColor.Blue.ordinal()));
            assertEquals(AEColor.Blue, world.point.getColor());
        }
    }

    @Test
    public void isolatedPointAllowsAnotherPlayerToDyeAndClientCannotMutateColor() throws ReflectiveOperationException {
        RemovalWorld world = new RemovalWorld(false);
        world.point = isolatedPoint();
        world.point.setWorldObj(world);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString(
            "owner",
            UUID.randomUUID()
                .toString());
        world.point.readFromNBT(tag);
        EntityPlayer player = player(world, false);
        ItemStack dye = new ItemStack(new ItemDye(), 3, 1);
        player.inventory.setInventorySlotContents(0, dye);
        new BlockNetworkAccessPoint().onBlockActivated(world, 0, 64, 0, player, 1, 0, 0, 0);
        assertEquals(2, dye.stackSize);
        assertEquals(AEColor.Red, world.point.getColor());
        world.isRemote = true;
        assertFalse(world.point.recolourBlock(ForgeDirection.UP, AEColor.Red, null));
    }

    @Test
    public void creativeRemovalIsImmediateEvenWhenCallerRequestsHarvesting() throws ReflectiveOperationException {
        for (boolean remote : new boolean[] { false, true }) {
            for (boolean willHarvest : new boolean[] { false, true }) {
                RemovalWorld world = new RemovalWorld(remote);
                EntityPlayer player = player(world, true);
                assertTrue(new BlockNetworkAccessPoint().removedByPlayer(world, player, 10, 64, 20, willHarvest));
                assertEquals("Creative must remove the block without waiting for harvestBlock", 1, world.removals);
                assertArrayEquals(new int[] { 10, 64, 20 }, world.removedPosition);
            }
        }
    }

    @Test
    public void survivalHarvestKeepsTileAvailableForDropsAndOtherRemovalPropagatesWorldResult()
        throws ReflectiveOperationException {
        RemovalWorld world = new RemovalWorld(false);
        EntityPlayer player = player(world, false);
        BlockNetworkAccessPoint block = new BlockNetworkAccessPoint();
        assertTrue(block.removedByPlayer(world, player, 10, 64, 20, true));
        assertEquals(0, world.removals);
        assertTrue(block.removedByPlayer(world, player, 10, 64, 20, false));
        assertEquals(1, world.removals);
        world.result = false;
        assertFalse(block.removedByPlayer(world, player, 10, 64, 20, false));
        assertEquals(2, world.removals);
    }

    private static TileNetworkAccessPoint isolatedPoint() throws ReflectiveOperationException {
        TileNetworkAccessPoint point = new TileNetworkAccessPoint();
        Field proxy = TileNetworkAccessPoint.class.getDeclaredField("proxy");
        proxy.setAccessible(true);
        proxy.set(point, new AENetworkProxy(point, "test", null, true) {

            @Override
            public IGridNode getNode() {
                return null;
            }
        });
        return point;
    }

    private static EntityPlayer player(World world, boolean creative) throws ReflectiveOperationException {
        // EntityPlayer's constructor loads every vanilla crafting recipe. This fixture needs only its game mode.
        EntityPlayer player = allocate(RemovalPlayer.class);
        player.worldObj = world;
        player.capabilities = new PlayerCapabilities();
        player.capabilities.isCreativeMode = creative;
        player.inventory = new InventoryPlayer(player);
        return player;
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Class<?> allocatorClass = Class.forName("sun.misc.Unsafe");
        Field instance = allocatorClass.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        return type.cast(
            allocatorClass.getMethod("allocateInstance", Class.class)
                .invoke(instance.get(null), type));
    }

    private static final class RemovalPlayer extends EntityPlayer {

        private boolean sneaking;
        private int guiOpens;

        private RemovalPlayer() {
            super(null, null);
        }

        @Override
        public boolean isSneaking() {
            return sneaking;
        }

        @Override
        public void openGui(Object mod, int id, World world, int x, int y, int z) {
            guiOpens++;
        }

        @Override
        public UUID getUniqueID() {
            return OWNER;
        }

        @Override
        public void addChatMessage(IChatComponent message) {}

        @Override
        public ChunkCoordinates getPlayerCoordinates() {
            return new ChunkCoordinates(0, 64, 0);
        }

        @Override
        public boolean canCommandSenderUseCommand(int permissionLevel, String command) {
            return false;
        }
    }

    /** No chunks, disk files or game client: record only the World deletion invoked by the real block method. */
    private static final class RemovalWorld extends World {

        private int removals;
        private int[] removedPosition;
        private boolean result = true;
        private boolean canMine = true;
        private TileNetworkAccessPoint point;
        private final ArrayList<ItemStack> drops = new ArrayList<>();

        private RemovalWorld(boolean remote) {
            super(
                (ISaveHandler) null,
                "test",
                new WorldProviderSurface(),
                new WorldSettings(0, WorldSettings.GameType.SURVIVAL, false, false, WorldType.DEFAULT),
                new Profiler());
            isRemote = remote;
        }

        @Override
        public boolean setBlockToAir(int x, int y, int z) {
            removals++;
            removedPosition = new int[] { x, y, z };
            return result;
        }

        @Override
        public boolean canMineBlock(EntityPlayer player, int x, int y, int z) {
            return canMine;
        }

        @Override
        public boolean spawnEntityInWorld(Entity entity) {
            drops.add(((EntityItem) entity).getEntityItem());
            return true;
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return point;
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            return 0;
        }

        @Override
        public void markTileEntityChunkModified(int x, int y, int z, TileEntity tile) {}

        @Override
        public Block getBlock(int x, int y, int z) {
            return Blocks.air;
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

    private static final class Wrench extends Item implements IAEWrench {

        private Wrench() {
            setHarvestLevel("wrench", 0);
        }

        @Override
        public boolean canWrench(ItemStack stack, EntityPlayer player, int x, int y, int z) {
            return true;
        }
    }

    private static void setStatic(Field field, Object value) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field instance = unsafe.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        Object allocator = instance.get(null);
        Object base = unsafe.getMethod("staticFieldBase", Field.class)
            .invoke(allocator, field);
        long offset = (Long) unsafe.getMethod("staticFieldOffset", Field.class)
            .invoke(allocator, field);
        unsafe.getMethod("putObject", Object.class, long.class, Object.class)
            .invoke(allocator, base, offset, value);
    }
}
