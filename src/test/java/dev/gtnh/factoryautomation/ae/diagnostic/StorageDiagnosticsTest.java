package dev.gtnh.factoryautomation.ae.diagnostic;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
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

import appeng.api.config.AccessRestriction;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IMachineSet;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.parts.IPartHost;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.AECableType;
import appeng.api.util.IConfigManager;
import appeng.api.util.IReadOnlyCollection;
import appeng.me.storage.MEInventoryHandler;
import appeng.parts.misc.PartStorageBus;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessBus;

public class StorageDiagnosticsTest {

    @Test
    public void sameContainerFindsWiredAndWirelessBusesAndNeverQueriesItemAmounts() throws Exception {
        Fixture fixture = new Fixture();
        fixture.bus(0, ForgeDirection.EAST, false);
        fixture.bus(2, ForgeDirection.WEST, true);
        StorageDiagnostics.Report report = fixture.scan();
        assertEquals(1, report.groups);
        assertEquals(2, report.rows.size());
        assertEquals(
            "inventory",
            report.rows.get(0)
                .getString("reason"));
        assertTrue(report.mayView(null));
        fixture.allowed = false;
        assertFalse(report.mayView(null));
        assertTrue(
            report.rows.get(1)
                .getBoolean("wireless"));
        assertEquals(
            ForgeDirection.WEST.ordinal(),
            report.rows.get(1)
                .getInteger("side"));
        assertEquals(
            1,
            report.rows.get(1)
                .getInteger("targetX"));
    }

    @Test
    public void distinctInterfacesOfTheSameSubnetAreGroupedByTheActualAeGrid() throws Exception {
        Fixture fixture = new Fixture();
        Fixture subnet = new Fixture();
        fixture.bus(0, ForgeDirection.EAST, false).target = subnet.grid;
        fixture.bus(4, ForgeDirection.EAST, true).target = subnet.grid;
        StorageDiagnostics.Report report = fixture.scan();
        assertEquals(2, report.grids);
        assertEquals(1, report.groups);
        assertEquals(
            "network",
            report.rows.get(0)
                .getString("reason"));
        assertTrue(report.mayView(null));
        subnet.allowed = false;
        assertFalse(report.mayView(null));
    }

    @Test
    public void inactiveWriteOnlyAndNonInventoryTargetsDoNotCreateFalseDuplicates() throws Exception {
        Fixture fixture = new Fixture();
        fixture.bus(0, ForgeDirection.EAST, false);
        fixture.bus(2, ForgeDirection.WEST, false).active = false;
        fixture.bus(2, ForgeDirection.WEST, false).access = AccessRestriction.WRITE;
        fixture.bus(2, ForgeDirection.WEST, false).handler = null;
        assertEquals(0, fixture.scan().groups);
    }

    @Test
    public void itemAndFluidInventoriesAtTheSamePositionStaySeparate() throws Exception {
        Fixture fixture = new Fixture();
        fixture.bus(0, ForgeDirection.EAST, false);
        fixture.bus(2, ForgeDirection.WEST, false).channel = stackType("fluid");
        assertEquals(0, fixture.scan().groups);
    }

    @Test
    public void securityDenialAndUnloadedTargetsAreReportedWithoutFetchingTheirInventory() throws Exception {
        Fixture fixture = new Fixture();
        fixture.bus(0, ForgeDirection.EAST, false);
        fixture.allowed = false;
        assertEquals("permission", fixture.scan().error);
        fixture.allowed = true;
        Fixture denied = new Fixture();
        denied.allowed = false;
        fixture.buses.get(0).target = denied.grid;
        assertEquals(1, fixture.scan().skipped);
        fixture.world.loaded = false;
        assertEquals(1, fixture.scan().skipped);
        assertEquals(0, fixture.scan().groups);
    }

    private static final class Fixture {

        final TestWorld world = new TestWorld();
        final List<TestBus> buses = new ArrayList<>();
        final UUID id = UUID.randomUUID();
        boolean allowed = true;
        final ISecurityGrid security = proxy(ISecurityGrid.class, (method, args) -> {
            if (method.equals("hasPermission")) return allowed;
            throw new AssertionError(method);
        });
        final IGrid grid = proxy(IGrid.class, (method, args) -> switch (method) {
            case "getId" -> id;
            case "getCache" -> security;
            case "getMachinesClasses" -> collection(
                IReadOnlyCollection.class,
                Collections.singletonList(TestBus.class));
            case "getMachines" -> collection(
                IMachineSet.class,
                buses.stream()
                    .map(bus -> bus.node)
                    .collect(java.util.stream.Collectors.toList()));
            default -> throw new AssertionError(method);
        });
        final AccessTile tile = new AccessTile();

        Fixture() {
            tile.node = proxy(IGridNode.class, (method, args) -> {
                if (method.equals("getGrid")) return grid;
                throw new AssertionError(method);
            });
        }

        TestBus bus(int x, ForgeDirection side, boolean wireless) throws Exception {
            TestBus bus = allocate(TestBus.class);
            bus.active = true;
            bus.access = AccessRestriction.READ_WRITE;
            bus.channel = stackType("item");
            bus.handler = allocate(ReadHandler.class);
            bus.side = side;
            bus.tile = wireless ? new TileWirelessBus() : new TileEntity();
            bus.tile.setWorldObj(world);
            bus.tile.xCoord = x;
            bus.tile.yCoord = 64;
            bus.host = proxy(IPartHost.class, (method, args) -> {
                if (method.equals("getTile")) return bus.tile;
                throw new AssertionError(method);
            });
            bus.settings = proxy(IConfigManager.class, (method, args) -> {
                if (method.equals("getSetting")) return bus.access;
                throw new AssertionError(method);
            });
            bus.node = proxy(IGridNode.class, (method, args) -> switch (method) {
                case "getMachine" -> bus;
                case "isActive" -> bus.active;
                default -> throw new AssertionError(method);
            });
            buses.add(bus);
            return bus;
        }

        StorageDiagnostics.Report scan() {
            return StorageDiagnostics.scan(tile, null);
        }
    }

    private static final class AccessTile extends TileEntity implements IGridHost {

        IGridNode node;

        public IGridNode getGridNode(ForgeDirection direction) {
            return node;
        }

        public AECableType getCableConnectionType(ForgeDirection direction) {
            return AECableType.NONE;
        }

        public void securityBreak() {
            throw new AssertionError("Read-only diagnostic cannot break a device");
        }
    }

    private static final class TestBus extends PartStorageBus {

        private TileEntity tile;
        private IPartHost host;
        private ForgeDirection side;
        private IConfigManager settings;
        private IAEStackType<?> channel;
        private IGrid target;
        private IGridNode node;
        private boolean active;
        private AccessRestriction access;
        private MEInventoryHandler<?> handler;

        private TestBus() {
            super((ItemStack) null);
        }

        public IPartHost getHost() {
            return host;
        }

        public ForgeDirection getSide() {
            return side;
        }

        public IConfigManager getConfigManager() {
            return settings;
        }

        public IAEStackType<?> getStackType() {
            return channel;
        }

        public IGrid getConnectedGrid() {
            return target;
        }

        public MEInventoryHandler<?> getInternalHandler() {
            return handler;
        }
    }

    private static final class ReadHandler extends MEInventoryHandler {

        private ReadHandler() {
            super(null, null);
        }

        public AccessRestriction getAccess() {
            return AccessRestriction.READ_WRITE;
        }
    }

    private static final class TestWorld extends World {

        boolean loaded = true;
        final TileEntity target = new TileEntity();

        TestWorld() {
            super(
                (ISaveHandler) null,
                "test",
                new WorldProviderSurface(),
                new WorldSettings(0, WorldSettings.GameType.SURVIVAL, false, false, WorldType.DEFAULT),
                new Profiler());
        }

        public boolean blockExists(int x, int y, int z) {
            return loaded;
        }

        public TileEntity getTileEntity(int x, int y, int z) {
            assertTrue("Do not load an unloaded target", loaded);
            return target;
        }

        protected IChunkProvider createChunkProvider() {
            return null;
        }

        protected int func_152379_p() {
            return 0;
        }

        public Entity getEntityByID(int id) {
            return null;
        }
    }

    private interface Invocation {

        Object call(String method, Object[] arguments);
    }

    private static <T> T proxy(Class<T> type, Invocation invocation) {
        return type.cast(
            Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[] { type },
                (proxy, method, args) -> invocation.call(method.getName(), args)));
    }

    private static <T> T collection(Class<T> type, List<?> values) {
        return proxy(type, (method, args) -> switch (method) {
            case "iterator" -> values.iterator();
            case "size" -> values.size();
            case "isEmpty" -> values.isEmpty();
            case "contains" -> values.contains(args[0]);
            default -> throw new AssertionError(method);
        });
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field field = allocator.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(
            allocator.getMethod("allocateInstance", Class.class)
                .invoke(field.get(null), type));
    }

    private static IAEStackType<?> stackType(String id) {
        return proxy(IAEStackType.class, (method, args) -> {
            if (method.equals("getId")) return id;
            throw new AssertionError("Diagnostic must not ask for inventory amounts: " + method);
        });
    }
}
