package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.networking.GridFlags;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.me.cache.EnergyGridCache;
import appeng.me.helpers.AENetworkProxy;
import dev.gtnh.factoryautomation.mixin.MixinWirelessProxy;

/**
 * In-memory loaded server tiles exercise the real binding and scheduler without starting Minecraft or touching disk.
 */
public class WirelessEnergyBindingTest {

    private Map<Integer, WorldServer> dimensions;
    private WorldServer previous;
    private TestWorld world;
    private WirelessNetworkData data;
    private UUID owner;
    private UUID id;
    private FakeNode main;
    private FakeEndpoint child;
    private TileNetworkAccessPoint point;
    private WirelessBinding binding;
    private final Map<Integer, WorldServer> extraDimensions = new HashMap<>();

    @BeforeClass
    public static void registerDamageHelperBeforeVanillaItemReferencesAreInitialized() throws Exception {
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 288, "minecraft:feather", new Item());
    }

    @Before
    @SuppressWarnings("unchecked")
    public void setup() throws Exception {
        dimensions = (Map<Integer, WorldServer>) field(DimensionManager.class, "worlds").get(null);
        world = allocate(TestWorld.class);
        world.tiles = new HashMap<>();
        field(World.class, "provider").set(world, new WorldProviderSurface());
        world.mapStorage = new MapStorage(null);
        previous = dimensions.put(0, world);
        WirelessRuntime.clear();
        data = WirelessNetworkData.get();
        owner = UUID.randomUUID();
        id = data.directory()
            .create(owner).id;
        main = new FakeNode();
        child = new FakeEndpoint();
        child.tile.setWorldObj(world);
        child.tile.xCoord = 10;
        world.tiles.put(10, child.tile);
        point = point(0, main);
        binding = new WirelessBinding(child);
        restore(data.worldId(), owner);
    }

    @After
    public void cleanup() {
        WirelessRuntime.clear();
        if (dimensions == null) return;
        extraDimensions.forEach((dimension, old) -> {
            if (old == null) dimensions.remove(dimension);
            else dimensions.put(dimension, old);
        });
        if (previous == null) dimensions.remove(0);
        else dimensions.put(0, previous);
    }

    @Test
    public void selectsPowerSourceWithoutChannelsOrAlreadyPoweredChildAndNeverMergesGrids() throws Exception {
        IGrid independent = child.node.grid;
        binding.tick(new WirelessChannels(), 20);
        assertSame(main.energy, binding.energySource());
        assertSame(independent, child.node.grid);
        assertNotSame(main.grid, child.node.grid);
        assertNull(field(WirelessBinding.class, "connection").get(binding));
        assertEquals("no_power", binding.status());
        assertEquals(123, child.node.playerId);
    }

    @Test
    public void permissionRevocationStopsImmediatelyAndRestorationCanReconnect() {
        binding.tick(new WirelessChannels(), 20);
        main.allowed = false;
        assertNull(binding.energySource());
        assertEquals("denied", binding.status());
        main.allowed = true;
        binding.tick(new WirelessChannels(), 40);
        assertSame(main.energy, binding.energySource());
    }

    @Test
    public void cachedPointUnloadingStopsPowerAndSharedLoadedPointIsChosenAtNextPass() throws Exception {
        TileNetworkAccessPoint second = point(1, main);
        binding.tick(new WirelessChannels(), 20);
        assertSame(point, field(WirelessBinding.class, "targetPoint").get(binding));
        world.tiles.remove(0);
        assertNull(binding.energySource());
        assertEquals("offline", binding.status());
        binding.tick(new WirelessChannels(), 40);
        assertSame(main.energy, binding.energySource());
        assertSame(second, field(WirelessBinding.class, "targetPoint").get(binding));
    }

    @Test
    public void nodeTopologyChangeInvalidatesCacheAndChildCannotSupplyItself() {
        binding.tick(new WirelessChannels(), 20);
        main.grid = child.node.grid;
        assertNull(binding.energySource());
        binding.tick(new WirelessChannels(), 40);
        assertNull(binding.energySource());
        assertEquals("same_network", binding.status());
    }

    @Test
    public void removedNumberOrWrongWorldCannotSupplyPowerAndDifferentPlacerDoesNotBlockAuthorizedBinder()
        throws Exception {
        binding.tick(new WirelessChannels(), 20);
        data.directory()
            .untrack(point.location());
        assertTrue(
            data.directory()
                .delete(id));
        assertNull(binding.energySource());
        assertEquals("missing", binding.status());
        id = data.directory()
            .create(owner).id;
        point = point(0, main);
        restore(UUID.randomUUID(), owner);
        binding.tick(new WirelessChannels(), 40);
        assertEquals("missing", binding.status());
        restore(data.worldId(), UUID.randomUUID());
        binding.tick(new WirelessChannels(), 60);
        assertSame(main.energy, binding.energySource());
        main.allowed = false;
        assertNull(binding.energySource());
        assertEquals("denied", binding.status());
    }

    @Test
    public void cachedValidationDoesNotRescanAllNumberedPointsOnEveryDraw() throws Exception {
        binding.tick(new WirelessChannels(), 20);
        // Cached validation is independent of the directory's loaded-point collection until the next scheduler pass.
        ((Map<?, ?>) field(WirelessRuntime.class, "accessPoints").get(null)).clear();
        assertSame(main.energy, binding.energySource());
        assertSame(main.energy, binding.energySource());
        world.tiles.remove(10);
        assertNull(binding.energySource());
    }

    @Test
    public void sameCoordinatesInDifferentDimensionsKeepSeparatePointMemberships() throws Exception {
        TestWorld other = dimension(4242);
        NetworkDirectory.Entry second = data.directory()
            .create(owner);
        TileNetworkAccessPoint otherPoint = point(other, 0, main, second.id);
        assertNotEquals(point.location(), otherPoint.location());
        assertEquals(1, WirelessRuntime.pointCount(id));
        assertEquals(1, WirelessRuntime.pointCount(second.id));
        otherPoint.broken();
        other.tiles.remove(0);
        assertEquals(0, WirelessRuntime.pointCount(second.id));
        assertEquals(1, WirelessRuntime.pointCount(id));
        assertSame(point, WirelessRuntime.access(id));
    }

    @Test
    public void crossDimensionPowerDisconnectsOnSourceUnloadAndRecoversFromNewWorldInstance() throws Exception {
        TestWorld other = dimension(4242);
        world.tiles.remove(0);
        WirelessRuntime.remove(point);
        data.directory()
            .untrack(point.location());
        TileNetworkAccessPoint remote = point(other, 0, main, id);
        binding.tick(new WirelessChannels(), 20);
        assertSame(main.energy, binding.energySource());
        dimensions.remove(4242);
        assertFalse(WirelessRuntime.loaded(remote));
        assertNull(binding.energySource());
        assertEquals("offline", binding.status());
        assertEquals(1, WirelessRuntime.pointCount(id));
        assertFalse(
            data.directory()
                .delete(id));
        binding.tick(new WirelessChannels(), 40);
        assertNull(binding.energySource());
        TestWorld reloaded = newWorld(4242);
        dimensions.put(4242, reloaded);
        TileNetworkAccessPoint replacement = point(reloaded, 0, main, id);
        assertNotSame(other, reloaded);
        assertFalse(WirelessRuntime.loaded(remote));
        binding.tick(new WirelessChannels(), 60);
        assertSame(main.energy, binding.energySource());
        assertSame(replacement, field(WirelessBinding.class, "targetPoint").get(binding));
        assertEquals(1, WirelessRuntime.pointCount(id));
    }

    @Test
    public void independentSaveRejectsOldBindingEvenWhenNetworkUuidAndCoordinatesAreIdentical() throws Exception {
        binding.tick(new WirelessChannels(), 20);
        assertSame(main.energy, binding.energySource());
        UUID originalSave = data.worldId();
        TestWorld secondSave = newWorld(0);
        dimensions.put(0, secondSave);
        WirelessRuntime.clear();
        WirelessNetworkData secondData = WirelessNetworkData.get();
        assertNotEquals(originalSave, secondData.worldId());
        assertTrue(
            secondData.directory()
                .restore(new NetworkDirectory.Entry(id, owner, 1, "Same number")));
        point(secondSave, 0, main, id);
        child.tile.setWorldObj(secondSave);
        secondSave.tiles.put(10, child.tile);
        binding.tick(new WirelessChannels(), 40);
        assertNull(binding.energySource());
        assertEquals("missing", binding.status());
        assertFalse(WirelessRuntime.loaded(point));
        dimensions.put(0, world);
        WirelessRuntime.clear();
        WirelessRuntime.register(point);
        child.tile.setWorldObj(world);
        binding.tick(new WirelessChannels(), 60);
        assertEquals(
            originalSave,
            WirelessNetworkData.get()
                .worldId());
        assertSame(main.energy, binding.energySource());
    }

    private TestWorld dimension(int id) throws Exception {
        TestWorld result = newWorld(id);
        extraDimensions.put(id, dimensions.put(id, result));
        return result;
    }

    private static TestWorld newWorld(int id) throws Exception {
        TestWorld result = allocate(TestWorld.class);
        result.tiles = new HashMap<>();
        WorldProviderSurface provider = new WorldProviderSurface();
        provider.dimensionId = id;
        field(World.class, "provider").set(result, provider);
        result.mapStorage = new MapStorage(null);
        return result;
    }

    @Test
    public void receiverHasSixPhysicalSidesZeroIdleDrawAndNoChannelFlagWhileOtherWirelessDevicesStayIsolated()
        throws Exception {
        TileWirelessEnergyReceiver receiver = new TileWirelessEnergyReceiver();
        assertEquals(
            0,
            receiver.getProxy()
                .getIdlePowerUsage(),
            0);
        assertEquals(
            EnumSet.of(GridFlags.CANNOT_CARRY),
            receiver.getProxy()
                .getFlags());
        EnumSet<ForgeDirection> sides = EnumSet.complementOf(EnumSet.of(ForgeDirection.UNKNOWN));
        assertEquals(
            sides,
            receiver.getProxy()
                .getConnectableSides());
        assertNull(
            receiver.wirelessState()
                .binding()
                .energySource());
        MixinWirelessProxy mixin = new MixinWirelessProxy() {};
        Field host = field(MixinWirelessProxy.class, "gp");
        java.lang.reflect.Method filter = MixinWirelessProxy.class
            .getDeclaredMethod("factoryautomation$wirelessSides", EnumSet.class);
        filter.setAccessible(true);
        host.set(mixin, receiver);
        assertSame(sides, filter.invoke(mixin, sides));
        host.set(mixin, allocate(WirelessNativeTiles.IOPort.class));
        assertEquals(EnumSet.noneOf(ForgeDirection.class), filter.invoke(mixin, sides));
    }

    private void restore(UUID savedWorld, UUID savedOwner) {
        NBTTagCompound root = new NBTTagCompound(), saved = new NBTTagCompound();
        saved.setString("network", id.toString());
        saved.setString("world", savedWorld.toString());
        saved.setString("boundBy", savedOwner.toString());
        saved.setInteger("playerId", 123);
        root.setTag("factoryWireless", saved);
        binding.load(root);
    }

    private TileNetworkAccessPoint point(int x, FakeNode node) throws Exception {
        return point(world, x, node, id);
    }

    private TileNetworkAccessPoint point(TestWorld host, int x, FakeNode node, UUID network) throws Exception {
        TileNetworkAccessPoint point = allocate(TileNetworkAccessPoint.class);
        point.setWorldObj(host);
        point.xCoord = x;
        field(TileNetworkAccessPoint.class, "network").set(point, network);
        field(TileNetworkAccessPoint.class, "owner").set(point, owner);
        field(TileNetworkAccessPoint.class, "proxy").set(point, new FakeProxy(node));
        host.tiles.put(x, point);
        WirelessRuntime.register(point);
        return point;
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        return type.cast(
            allocator.getMethod("allocateInstance", Class.class)
                .invoke(field(allocator, "theUnsafe").get(null), type));
    }

    private final class FakeEndpoint implements WirelessEndpoint {

        private final TileEntity tile = new TileEntity();
        private final FakeNode node = new FakeNode();
        private final FakeProxy proxy = new FakeProxy(node);

        @Override
        public TileEntity tile() {
            return tile;
        }

        @Override
        public AENetworkProxy proxy() {
            return proxy;
        }

        @Override
        public UUID owner() {
            return owner;
        }

        @Override
        public boolean loaded() {
            return WirelessRuntime.loaded(tile);
        }

        @Override
        public boolean energyOnly() {
            return true;
        }

        @Override
        public void openGui(EntityPlayer player) {}
    }

    private static final class FakeNode {

        private boolean allowed = true;
        private int playerId;
        private final IEnergyGrid energy = new EnergyGridCache(null);
        private IGrid grid = (IGrid) Proxy
            .newProxyInstance(getClass().getClassLoader(), new Class<?>[] { IGrid.class }, (proxy, method, args) -> {
                if (method.getName()
                    .equals("getCache") && args[0] == IEnergyGrid.class) return energy;
                throw new AssertionError(
                    "Energy binding must not use channels, storage or crafting: " + method.getName());
            });
        private final IGridNode node = (IGridNode) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IGridNode.class },
            (proxy, method, args) -> {
                return switch (method.getName()) {
                    case "getGrid" -> grid;
                    case "getPlayerID" -> playerId;
                    case "setPlayerID" -> {
                        playerId = (int) args[0];
                        yield null;
                    }
                    case "getConnections" -> Collections.emptyList();
                    default -> throw new AssertionError(
                        "Cold start must not depend on node activity: " + method.getName());
                };
            });
        private final ISecurityGrid security = (ISecurityGrid) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { ISecurityGrid.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("hasPermission")) return allowed && args[0].equals(123);
                throw new UnsupportedOperationException(method.getName());
            });
    }

    private static final class FakeProxy extends AENetworkProxy {

        private final FakeNode fake;

        private FakeProxy(FakeNode node) {
            super(null, "test", null, true);
            fake = node;
        }

        @Override
        public IGridNode getNode() {
            return fake.node;
        }

        @Override
        public ISecurityGrid getSecurity() {
            return fake.security;
        }
    }

    private static final class TestWorld extends WorldServer {

        private Map<Integer, TileEntity> tiles;

        private TestWorld() {
            super(null, null, "test", 0, (WorldSettings) null, new Profiler());
        }

        @Override
        public boolean blockExists(int x, int y, int z) {
            return tiles.containsKey(x);
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return tiles.get(x);
        }
    }
}
