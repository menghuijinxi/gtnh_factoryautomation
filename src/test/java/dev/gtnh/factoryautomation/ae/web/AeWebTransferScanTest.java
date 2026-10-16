package dev.gtnh.factoryautomation.ae.web;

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

import org.junit.After;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import com.google.gson.JsonObject;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IMachineSet;
import appeng.api.parts.IPartHost;
import appeng.api.parts.PartItemStack;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.IReadOnlyCollection;
import appeng.me.storage.MEInventoryHandler;
import appeng.parts.misc.PartStorageBus;
import appeng.util.item.AEItemStack;
import appeng.util.item.AEItemStackType;
import dev.gtnh.factoryautomation.ae.diagnostic.TransferObservations;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class AeWebTransferScanTest {

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @AfterClass
    public static void restore() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    @After
    public void clear() {
        TransferObservations.clear();
    }

    @Test
    public void nativeStorageReadAndWriteHaveOppositeDirectionsAndIndependentAcceptedAmounts() throws Exception {
        Fixture owner = new Fixture(), subnet = new Fixture();
        TestBus bus = owner.bus(0, ForgeDirection.EAST, subnet.grid);
        AeWebTransfers.Scan scan = owner.scan(subnet);
        scan.scan(owner.grid);
        assertEquals(2, scan.edges.size());
        assertEquals(subnet.id(), scan.edges.get(0).from);
        assertEquals(owner.id(), scan.edges.get(0).to);
        assertEquals(owner.id(), scan.edges.get(1).from);
        assertEquals(subnet.id(), scan.edges.get(1).to);
        scan.result(owner.id(), "both");
        IAEItemStack input = (IAEItemStack) scan.resource.copy();
        input.setStackSize(64);
        TransferObservations.extraction(
            bus.handler,
            input,
            Actionable.MODULATE,
            () -> input.copy()
                .setStackSize(7));
        TransferObservations.insertion(
            bus.handler,
            input,
            Actionable.MODULATE,
            () -> input.copy()
                .setStackSize(24));
        assertEquals(
            "7",
            scan.edges.get(0)
                .json(scan.resource)
                .get("amount")
                .getAsString());
        assertEquals(
            "40",
            scan.edges.get(1)
                .json(scan.resource)
                .get("amount")
                .getAsString());
        bus.handler.setBaseAccess(AccessRestriction.READ);
        scan.edges.clear();
        scan.scan(owner.grid);
        assertEquals(1, scan.edges.size());
        assertEquals("storage-read", scan.edges.get(0).kind);
        bus.handler.setBaseAccess(AccessRestriction.WRITE);
        bus.active = false;
        scan.edges.clear();
        scan.scan(owner.grid);
        assertEquals(1, scan.edges.size());
        assertEquals("storage-write", scan.edges.get(0).kind);
        assertFalse(scan.edges.get(0).active);
        assertFalse(
            scan.edges.get(0)
                .json(scan.resource)
                .get("observing")
                .getAsBoolean());
    }

    @Test
    public void inaccessibleSubnetsAndUnloadedTargetsCannotAppearInTheGraph() throws Exception {
        Fixture owner = new Fixture(), hidden = new Fixture();
        owner.bus(0, ForgeDirection.EAST, hidden.grid);
        AeWebTransfers.Scan scan = owner.scan();
        scan.scan(owner.grid);
        assertTrue(scan.edges.isEmpty());
        assertEquals(1, scan.skipped);
        assertEquals(
            1,
            scan.result(owner.id(), "out")
                .getAsJsonArray("nodes")
                .size());
        owner.world.loaded = false;
        owner.world.lookups = 0;
        scan.scan(owner.grid);
        assertEquals(0, owner.world.lookups);
        assertEquals(2, scan.skipped);
    }

    @Test
    public void sharedContainersRemainIntermediateNodesInsteadOfClaimingOneAtomicNetworkTransfer() throws Exception {
        Fixture first = new Fixture(), second = new Fixture(first.world);
        TestBus output = first.bus(0, ForgeDirection.EAST, null);
        output.handler.setBaseAccess(AccessRestriction.WRITE);
        TestBus input = second.bus(2, ForgeDirection.WEST, null);
        input.handler.setBaseAccess(AccessRestriction.READ);
        AeWebTransfers.Scan scan = first.scan(second);
        scan.scan(first.grid);
        scan.scan(second.grid);
        JsonObject result = scan.result(first.id(), "out");
        assertEquals(
            3,
            result.getAsJsonArray("nodes")
                .size());
        assertEquals(
            2,
            result.getAsJsonArray("edges")
                .size());
        assertEquals(scan.edges.get(0).to, scan.edges.get(1).from);
        assertTrue(scan.edges.get(0).to.startsWith("container:"));
        assertEquals(second.id(), scan.edges.get(1).to);
    }

    @Test
    public void portLimitIsReportedEvenWhenTheFirstNetworkExactlyFillsTheBudget() throws Exception {
        Fixture first = new Fixture(), second = new Fixture();
        TestBus bus = first.bus(0, ForgeDirection.EAST, null);
        first.machines.clear();
        first.machines.addAll(Collections.nCopies(AeWebTransfers.MAX_PORTS, bus.node));
        second.bus(0, ForgeDirection.EAST, null);
        AeWebTransfers.Scan scan = first.scan(second);
        scan.scan(first.grid);
        assertFalse(scan.limited);
        scan.scan(second.grid);
        assertTrue(scan.limited);
        assertEquals(AeWebTransfers.MAX_PORTS, scan.ports);
        assertTrue(
            scan.result(first.id(), "out")
                .get("limited")
                .getAsBoolean());
    }

    private static final class Fixture {

        final TestWorld world;
        final UUID uuid = UUID.randomUUID();
        final List<IGridNode> machines = new ArrayList<>();
        final IGrid grid = proxy(IGrid.class, (method, args) -> switch (method) {
            case "getId" -> uuid;
            case "getMachinesClasses" -> collection(
                IReadOnlyCollection.class,
                Collections.singletonList(TestBus.class));
            case "getMachines" -> collection(IMachineSet.class, machines);
            default -> throw new AssertionError(method);
        });

        Fixture() {
            this(new TestWorld());
        }

        Fixture(TestWorld world) {
            this.world = world;
        }

        String id() {
            return "network:" + uuid;
        }

        TestBus bus(int x, ForgeDirection side, IGrid subnet) throws Exception {
            TestBus bus = allocate(TestBus.class);
            bus.tile = new TileEntity();
            bus.tile.setWorldObj(world);
            bus.tile.xCoord = x;
            bus.tile.yCoord = 64;
            bus.side = side;
            bus.subnet = subnet;
            bus.active = true;
            bus.host = proxy(IPartHost.class, (method, args) -> {
                if (method.equals("getTile")) return bus.tile;
                throw new AssertionError(method);
            });
            bus.handler = handler();
            bus.node = proxy(IGridNode.class, (method, args) -> switch (method) {
                case "getMachine" -> bus;
                case "isActive" -> bus.active;
                default -> throw new AssertionError(method);
            });
            machines.add(bus.node);
            return bus;
        }

        AeWebTransfers.Scan scan(Fixture... others) {
            AeWebTransfers.Scan scan = new AeWebTransfers.Scan(AEItemStack.create(ToolBagTestItems.ordinary(1)));
            add(scan, this);
            for (Fixture other : others) add(scan, other);
            return scan;
        }

        private void add(AeWebTransfers.Scan scan, Fixture fixture) {
            scan.networks.put(fixture.grid, null);
            JsonObject row = new JsonObject();
            row.addProperty("id", fixture.id());
            row.addProperty("kind", "network");
            row.addProperty("name", fixture.id());
            scan.nodes.put(fixture.id(), row);
        }
    }

    private static final class TestBus extends PartStorageBus {

        TileEntity tile;
        IPartHost host;
        ForgeDirection side;
        IGrid subnet;
        IGridNode node;
        boolean active;
        MEInventoryHandler<IAEItemStack> handler;

        private TestBus() {
            super((ItemStack) null);
        }

        public IPartHost getHost() {
            return host;
        }

        public ForgeDirection getSide() {
            return side;
        }

        public IAEStackType<?> getStackType() {
            return AEItemStackType.ITEM_STACK_TYPE;
        }

        public IGrid getConnectedGrid() {
            return subnet;
        }

        public MEInventoryHandler<?> getInternalHandler() {
            return handler;
        }

        public ItemStack getItemStack(PartItemStack type) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static MEInventoryHandler<IAEItemStack> handler() {
        IMEInventoryHandler<IAEItemStack> inventory = proxy(IMEInventoryHandler.class, (method, args) -> {
            if (method.equals("getAccess")) return AccessRestriction.READ_WRITE;
            throw new AssertionError("Scan cannot query or move inventory: " + method);
        });
        return new MEInventoryHandler<>(inventory, AEItemStackType.ITEM_STACK_TYPE);
    }

    private static final class TestWorld extends World {

        boolean loaded = true;
        int lookups;
        final TileEntity target = new TileEntity();

        TestWorld() {
            super(
                (ISaveHandler) null,
                "test",
                new WorldProviderSurface(),
                new WorldSettings(0, WorldSettings.GameType.SURVIVAL, false, false, WorldType.DEFAULT),
                new Profiler());
            target.setWorldObj(this);
            target.xCoord = 1;
            target.yCoord = 64;
        }

        public boolean blockExists(int x, int y, int z) {
            return loaded;
        }

        public TileEntity getTileEntity(int x, int y, int z) {
            assertTrue("Unloaded chunks must not be fetched", loaded);
            lookups++;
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

        Object call(String method, Object[] args);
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
}
