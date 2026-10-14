package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.init.Blocks;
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
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.networking.IGridNode;
import appeng.api.util.AEColor;
import appeng.me.helpers.AENetworkProxy;

public class BlockNetworkAccessPointTest {

    private static final UUID OWNER = UUID.randomUUID();

    @BeforeClass
    public static void registerTestTile() {
        TileEntity.addMapping(TileNetworkAccessPoint.class, "factoryautomation_test_access_point");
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
        Class<?> allocatorClass = Class.forName("sun.misc.Unsafe");
        Field instance = allocatorClass.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        EntityPlayer player = (EntityPlayer) allocatorClass.getMethod("allocateInstance", Class.class)
            .invoke(instance.get(null), RemovalPlayer.class);
        player.worldObj = world;
        player.capabilities = new PlayerCapabilities();
        player.capabilities.isCreativeMode = creative;
        player.inventory = new InventoryPlayer(player);
        return player;
    }

    private static final class RemovalPlayer extends EntityPlayer {

        private RemovalPlayer() {
            super(null, null);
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
        private TileNetworkAccessPoint point;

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
}
