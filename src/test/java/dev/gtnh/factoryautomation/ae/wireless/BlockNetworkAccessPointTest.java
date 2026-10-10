package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Field;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.ISaveHandler;

import org.junit.Test;

public class BlockNetworkAccessPointTest {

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
        return player;
    }

    private static final class RemovalPlayer extends EntityPlayer {

        private RemovalPlayer() {
            super(null, null);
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
