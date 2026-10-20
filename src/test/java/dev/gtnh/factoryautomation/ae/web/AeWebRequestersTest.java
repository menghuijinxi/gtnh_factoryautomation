package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import com.glodblock.github.common.tile.TileLevelMaintainer;
import com.google.gson.JsonObject;

import appeng.api.features.LevelState;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.storage.data.IAEStack;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebFailure;

public class AeWebRequestersTest {

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @AfterClass
    public static void restore() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    @After
    public void cleanup() {
        WebCatalog.clear();
        AeWebRequesters.clear();
    }

    @Test
    public void nativeUpdatesKeepExactLongCountsAndWritePersistentConfiguration() throws Exception {
        Requester tile = tile();
        JsonObject input = input(tile, item());
        input.addProperty("quantity", "9007199254740993");
        input.addProperty("batch", Long.toString(Long.MAX_VALUE));
        AeWebRequesters.updateSlot(tile, 0, input);
        assertEquals(9007199254740993L, tile.requests[0].getQuantity());
        assertEquals(Long.MAX_VALUE, tile.requests[0].getBatchSize());
        assertTrue(tile.requests[0].isEnable());
        assertEquals(LevelState.Idle, tile.requests[0].getState());
        NBTTagCompound saved = new NBTTagCompound();
        tile.writeToNBTEvent(saved);
        NBTTagCompound request = saved.getTagList("Requests", 10)
            .getCompoundTagAt(0);
        assertEquals(9007199254740993L, request.getLong("quantity"));
        assertEquals(Long.MAX_VALUE, request.getLong("batch"));
        assertTrue(tile.saves > 0);
    }

    @Test
    public void fluidConfigurationUsesNativeFluidIdentityAndMillibucketCounts() throws Exception {
        Requester tile = tile();
        IAEStack<?> water = AEFluidStack.create(new FluidStack(FluidRegistry.WATER, 1));
        AeWebRequesters.updateSlot(tile, 0, input(tile, water));
        assertTrue(tile.requests[0].getAEStack() instanceof appeng.api.storage.data.IAEFluidStack);
        assertTrue(
            AeWebRequesters.slot(tile, 0)
                .getAsJsonObject("item")
                .get("fluid")
                .getAsBoolean());
        JsonObject off = input(tile, water);
        off.addProperty("quantity", "0");
        AeWebRequesters.updateSlot(tile, 0, off);
        assertEquals(LevelState.None, tile.requests[0].getState());
    }

    @Test
    public void changedConfigurationRejectsOldRevisionWhileStateChangesDoNot() throws Exception {
        Requester tile = tile();
        AeWebRequesters.updateSlot(tile, 0, input(tile, item()));
        JsonObject input = input(tile, item());
        field(TileLevelMaintainer.RequestInfo.class, "state").set(tile.requests[0], LevelState.NotFound);
        AeWebRequesters.updateSlot(tile, 0, input);
        tile.updateBatchSize(0, 999);
        failure("requester_changed", () -> AeWebRequesters.updateSlot(tile, 0, input));
        assertEquals(999, tile.requests[0].getBatchSize());
    }

    @Test
    public void invalidAmountsAndMissingResourcesLeaveNativeSlotUntouched() throws Exception {
        Requester tile = tile();
        AeWebRequesters.updateSlot(tile, 0, input(tile, item()));
        TileLevelMaintainer.RequestInfo original = tile.requests[0];
        for (String value : new String[] { "-1", "1.5", "1e3", "01", "", "9223372036854775808" }) {
            JsonObject input = input(tile, item());
            input.addProperty("batch", value);
            failure("invalid_requester_amount", () -> AeWebRequesters.updateSlot(tile, 0, input));
            assertSame(original, tile.requests[0]);
            assertEquals(10, original.getQuantity());
        }
        JsonObject missing = input(tile, item());
        missing.addProperty("key", "");
        failure("item_not_found", () -> AeWebRequesters.updateSlot(tile, 0, missing));
        assertSame(original, tile.requests[0]);
    }

    @Test
    public void runningLinkSurvivesQuantityAndEnableChangesButBlocksResourceRemoval() throws Exception {
        Requester tile = tile();
        AeWebRequesters.updateSlot(tile, 0, input(tile, item()));
        TileLevelMaintainer.RequestInfo info = tile.requests[0];
        ICraftingLink link = (ICraftingLink) Proxy.newProxyInstance(
            ICraftingLink.class.getClassLoader(),
            new Class<?>[] { ICraftingLink.class },
            (proxy, method, args) -> false);
        field(TileLevelMaintainer.RequestInfo.class, "link").set(info, link);
        JsonObject stop = input(tile, item());
        stop.addProperty("enabled", false);
        AeWebRequesters.updateSlot(tile, 0, stop);
        assertSame(info, tile.requests[0]);
        assertSame(link, field(TileLevelMaintainer.RequestInfo.class, "link").get(info));
        assertFalse(info.isEnable());
        JsonObject clear = input(tile, item());
        clear.addProperty("operation", "clear");
        failure("requester_busy", () -> AeWebRequesters.updateSlot(tile, 0, clear));
        assertSame(info, tile.requests[0]);
        field(TileLevelMaintainer.RequestInfo.class, "link").set(info, null);
        field(TileLevelMaintainer.RequestInfo.class, "job").set(info, new CompletableFuture<>());
        failure("requester_busy", () -> AeWebRequesters.updateSlot(tile, 0, clear));
        field(TileLevelMaintainer.RequestInfo.class, "job").set(info, null);
        AeWebRequesters.updateSlot(tile, 0, clear);
        assertNull(tile.requests[0]);
    }

    @Test
    public void discoveryUsesCurrentGridAndLoadedTileIdentityIncludingSubclasses() throws Exception {
        Requester tile = tile();
        TestWorld world = allocate(TestWorld.class);
        field(net.minecraft.world.World.class, "provider").set(world, new net.minecraft.world.WorldProviderSurface());
        world.tile = tile;
        tile.setWorldObj(world);
        final IGrid[] current = new IGrid[1];
        IGridNode node = (IGridNode) Proxy.newProxyInstance(
            IGridNode.class.getClassLoader(),
            new Class<?>[] { IGridNode.class },
            (proxy, method, args) -> method.getName()
                .equals("getMachine") ? tile : current[0]);
        IGrid grid = (IGrid) Proxy
            .newProxyInstance(IGrid.class.getClassLoader(), new Class<?>[] { IGrid.class }, (proxy, method, args) -> {
                if (method.getName()
                    .equals("getMachinesClasses")) return collection(Requester.class);
                if (method.getName()
                    .equals("getMachines")) return collection(node);
                throw new AssertionError(method.getName());
            });
        current[0] = grid;
        String id = AeWebRequesters.providers(grid)
            .keySet()
            .iterator()
            .next();
        JsonObject parameters = new JsonObject();
        assertEquals(
            1,
            AeWebRequesters.view(grid, parameters)
                .get("total")
                .getAsInt());
        assertEquals(
            5,
            AeWebRequesters.view(grid, parameters)
                .getAsJsonArray("requesters")
                .get(0)
                .getAsJsonObject()
                .getAsJsonArray("slots")
                .size());
        parameters.addProperty("offset", 1);
        assertEquals(
            0,
            AeWebRequesters.view(grid, parameters)
                .getAsJsonArray("requesters")
                .size());
        parameters.addProperty("offset", 0);
        parameters.addProperty("q", "not-a-requester");
        assertEquals(
            0,
            AeWebRequesters.view(grid, parameters)
                .get("total")
                .getAsInt());
        parameters.addProperty("q", "ME 请求器");
        assertEquals(
            1,
            AeWebRequesters.view(grid, parameters)
                .get("total")
                .getAsInt());
        assertEquals(
            id,
            AeWebRequesters.providers(grid)
                .keySet()
                .iterator()
                .next());
        current[0] = null;
        assertTrue(
            AeWebRequesters.providers(grid)
                .isEmpty());
        current[0] = grid;
        world.tile = null;
        assertTrue(
            AeWebRequesters.providers(grid)
                .isEmpty());
        world.tile = tile;
        field(TileEntity.class, "tileEntityInvalid").setBoolean(tile, true);
        assertTrue(
            AeWebRequesters.providers(grid)
                .isEmpty());
    }

    private static Object collection(Object value) {
        return Proxy.newProxyInstance(
            appeng.api.networking.IMachineSet.class.getClassLoader(),
            new Class<?>[] { appeng.api.networking.IMachineSet.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("iterator"))
                    return Collections.singletonList(value)
                        .iterator();
                if (method.getName()
                    .equals("size")) return 1;
                throw new AssertionError(method.getName());
            });
    }

    private static IAEStack<?> item() {
        return AEItemStack.create(new ItemStack(Items.apple));
    }

    private static Requester tile() throws Exception {
        Requester tile = allocate(Requester.class);
        field(TileLevelMaintainer.class, "requests").set(tile, new TileLevelMaintainer.RequestInfo[5]);
        return tile;
    }

    private static JsonObject input(Requester tile, IAEStack<?> item) {
        JsonObject input = new JsonObject();
        input.addProperty(
            "revision",
            AeWebRequesters.slot(tile, 0)
                .get("revision")
                .getAsString());
        input.addProperty(
            "key",
            AeWebResources.describe(item, 1)
                .get("key")
                .getAsString());
        input.addProperty("quantity", "10");
        input.addProperty("batch", "2");
        input.addProperty("enabled", true);
        return input;
    }

    private static void failure(String error, Runnable action) {
        try {
            action.run();
            fail("Expected " + error);
        } catch (WebFailure expected) {
            assertEquals(error, expected.getMessage());
        }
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

    private static class Requester extends TileLevelMaintainer {

        int saves;

        @Override
        public IGridNode getActionableNode() {
            return null;
        }

        @Override
        public void saveChanges() {
            saves++;
        }

        @Override
        public void markDirty() {
            saves++;
        }
    }

    private static class TestWorld extends WorldServer {

        TileEntity tile;

        private TestWorld() {
            super(null, null, "test", 0, (WorldSettings) null, new Profiler());
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return tile;
        }
    }
}
