package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.common.DimensionManager;

import org.junit.Test;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.util.AEColor;
import appeng.me.helpers.AENetworkProxy;

public class NetworkAccessPointVisualTest {

    @Test
    @SuppressWarnings("unchecked")
    public void serverSyncsLightOnlyWhenLiveNetworkStatusChangesAndDoesNotSaveOnlineState() throws Exception {
        Map<Integer, WorldServer> dimensions = (Map<Integer, WorldServer>) field(DimensionManager.class, "worlds")
            .get(null);
        VisualWorld world = world(false);
        WorldServer previous = dimensions.put(0, world);
        WirelessRuntime.clear();
        try {
            TileEntity.addMapping(TileNetworkAccessPoint.class, "factoryautomation_test_access_point_visual");
            TileNetworkAccessPoint point = new TileNetworkAccessPoint();
            point.setWorldObj(world);
            world.point = point;
            UUID owner = UUID.randomUUID();
            UUID network = WirelessNetworkData.get()
                .directory()
                .create(owner).id;
            field(TileNetworkAccessPoint.class, "network").set(point, network);
            field(TileNetworkAccessPoint.class, "owner").set(point, owner);
            field(TileNetworkAccessPoint.class, "ready").setBoolean(point, true);
            LiveProxy proxy = new LiveProxy();
            field(TileNetworkAccessPoint.class, "proxy").set(point, proxy);
            assertFalse(point.isOnline());
            refresh(point);
            assertTrue(point.isOnline());
            assertEquals("online", point.status());
            assertEquals(1, world.syncs);
            assertEquals(1, world.lightUpdates);
            assertEquals(6, new BlockNetworkAccessPoint().getLightValue(world, 0, 0, 0));
            assertTrue(
                packet(point).func_148857_g()
                    .getBoolean("factoryAccessOnline"));
            NBTTagCompound saved = new NBTTagCompound();
            point.writeToNBT(saved);
            assertFalse(saved.hasKey("factoryAccessOnline"));
            assertFalse(
                point.drop()
                    .getTagCompound()
                    .hasKey("factoryAccessOnline"));
            TileNetworkAccessPoint loaded = new TileNetworkAccessPoint();
            loaded.readFromNBT(saved);
            assertFalse(loaded.isOnline());

            for (int i = 0; i < 40; i++) point.updateEntity();
            assertEquals("Unchanged state must not send a packet every tick", 1, world.syncs);
            proxy.active = false;
            refresh(point);
            assertEquals("waiting", point.status());
            assertFalse(point.isOnline());
            assertEquals(2, world.syncs);
            assertEquals(0, new BlockNetworkAccessPoint().getLightValue(world, 0, 0, 0));
            assertFalse(
                packet(point).func_148857_g()
                    .getBoolean("factoryAccessOnline"));
            proxy.powered = false;
            refresh(point);
            assertEquals("no_power", point.status());
            assertEquals(2, world.syncs);
            proxy.active = proxy.powered = true;
            refresh(point);
            assertTrue(point.isOnline());
            assertEquals(3, world.syncs);

            WirelessRuntime.remove(point);
            WirelessNetworkData.get()
                .directory()
                .untrack(point.location());
            assertTrue(
                WirelessNetworkData.get()
                    .directory()
                    .delete(network));
            refresh(point);
            assertEquals("missing", point.status());
            assertFalse(point.isOnline());
            assertEquals(4, world.syncs);
            assertEquals(4, world.lightUpdates);

            // Reload a previously online chunk after its network was deleted while unloaded.
            saved.setString(
                "world",
                WirelessNetworkData.get()
                    .worldId()
                    .toString());
            loaded.readFromNBT(saved);
            loaded.setWorldObj(world);
            world.point = loaded;
            field(TileNetworkAccessPoint.class, "proxy").set(loaded, new LiveProxy());
            loaded.updateEntity();
            assertFalse(loaded.isOnline());
            assertEquals("missing", loaded.status());
            assertEquals("Startup must clear stale light even when the tile starts offline", 5, world.lightUpdates);
        } finally {
            WirelessRuntime.clear();
            if (previous == null) dimensions.remove(0);
            else dimensions.put(0, previous);
        }
    }

    @Test
    public void clientChangesColoredTextureAndRelightsOnPacketsAndLegacyPacketsTurnItOff() throws Exception {
        VisualWorld world = world(true);
        TileNetworkAccessPoint point = new TileNetworkAccessPoint();
        point.setWorldObj(world);
        world.point = point;
        BlockNetworkAccessPoint block = new BlockNetworkAccessPoint();
        Map<String, IIcon> icons = new HashMap<>();
        block.registerBlockIcons((IIconRegister) name -> {
            IIcon icon = (IIcon) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { IIcon.class },
                (proxy, method, args) -> null);
            icons.put(name, icon);
            return icon;
        });
        assertEquals(34, icons.size());
        for (AEColor color : AEColor.values()) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("factoryAccessColor", color.ordinal());
            String suffix = color.name()
                .toLowerCase(Locale.ROOT);
            for (boolean online : new boolean[] { true, false }) {
                tag.setBoolean("factoryAccessOnline", online);
                point.onDataPacket(null, new S35PacketUpdateTileEntity(0, 0, 0, 0, tag));
                assertEquals(online, point.isOnline());
                assertEquals(color, point.getColor());
                assertEquals(online ? 6 : 0, block.getLightValue(world, 0, 0, 0));
                for (int side = 0; side < 6; side++) {
                    assertSame(
                        icons.get("factoryautomation:network_access_point/" + (online ? "on_" : "off_") + suffix),
                        block.getIcon(world, 0, 0, 0, side));
                }
                int updates = world.lightUpdates;
                point.onDataPacket(null, new S35PacketUpdateTileEntity(0, 0, 0, 0, tag));
                assertEquals("Duplicate packet must not recalculate lighting", updates, world.lightUpdates);
            }
        }
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("factoryAccessOnline", true);
        point.onDataPacket(null, new S35PacketUpdateTileEntity(0, 0, 0, 0, tag));
        point.onDataPacket(null, new S35PacketUpdateTileEntity(0, 0, 0, 0, new NBTTagCompound()));
        assertFalse(point.isOnline());
        assertEquals(AEColor.Transparent, point.getColor());
        assertSame(icons.get("factoryautomation:network_access_point/off_transparent"), block.getIcon(0, 0));
    }

    @Test
    public void everyDyeHasAnOpaqueOfflineTextureAndAnAnimatedOnlineTexture() throws Exception {
        for (AEColor color : AEColor.values()) {
            String suffix = color.name()
                .toLowerCase(Locale.ROOT);
            String root = "/assets/factoryautomation/textures/blocks/network_access_point/";
            BufferedImage off = ImageIO.read(getClass().getResource(root + "off_" + suffix + ".png"));
            BufferedImage on = ImageIO.read(getClass().getResource(root + "on_" + suffix + ".png"));
            assertEquals(64, off.getWidth());
            assertEquals(64, off.getHeight());
            assertEquals(64, on.getWidth());
            assertEquals(256, on.getHeight());
            assertNotNull(getClass().getResource(root + "on_" + suffix + ".png.mcmeta"));
            boolean different = false;
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    assertEquals(255, off.getRGB(x, y) >>> 24);
                    assertEquals(255, on.getRGB(x, y) >>> 24);
                    if (off.getRGB(x, y) != on.getRGB(x, y)) different = true;
                }
            }
            assertTrue("Offline and online must look different for " + suffix, different);
        }
    }

    private static S35PacketUpdateTileEntity packet(TileNetworkAccessPoint point) {
        return (S35PacketUpdateTileEntity) point.getDescriptionPacket();
    }

    private static void refresh(TileNetworkAccessPoint point) {
        point.gridChanged();
        point.updateEntity();
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static VisualWorld world(boolean remote) throws Exception {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        VisualWorld world = (VisualWorld) allocator.getMethod("allocateInstance", Class.class)
            .invoke(field(allocator, "theUnsafe").get(null), VisualWorld.class);
        field(World.class, "provider").set(world, new WorldProviderSurface());
        world.mapStorage = new MapStorage(null);
        world.isRemote = remote;
        return world;
    }

    private static final class LiveProxy extends AENetworkProxy {

        private boolean active = true;
        private boolean powered = true;
        private final IGrid grid = (IGrid) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IGrid.class },
            (proxy, method, args) -> null);
        private final IGridNode node = (IGridNode) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IGridNode.class },
            (proxy, method, args) -> switch (method.getName()) {
            case "getGrid" -> grid;
            case "isActive" -> active;
            default -> throw new AssertionError(method.getName());
            });

        private LiveProxy() {
            super(null, "visual_test", null, true);
        }

        @Override
        public IGridNode getNode() {
            return node;
        }

        @Override
        public boolean isPowered() {
            return powered;
        }
    }

    private static final class VisualWorld extends WorldServer {

        private TileNetworkAccessPoint point;
        private int syncs;
        private int lightUpdates;

        private VisualWorld() {
            super(null, null, "test", 0, (WorldSettings) null, new Profiler());
        }

        @Override
        public boolean blockExists(int x, int y, int z) {
            return point != null;
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return point;
        }

        @Override
        public void markBlockForUpdate(int x, int y, int z) {
            syncs++;
        }

        @Override
        public boolean updateLightByType(EnumSkyBlock type, int x, int y, int z) {
            assertSame(EnumSkyBlock.Block, type);
            lightUpdates++;
            return true;
        }

        @Override
        public void markBlockRangeForRenderUpdate(int x, int y, int z, int endX, int endY, int endZ) {}
    }
}
