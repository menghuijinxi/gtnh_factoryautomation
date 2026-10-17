package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.util.item.AEFluidStack;
import dev.gtnh.portprobe.api.web.PresentationCache;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebPresentation;
import dev.gtnh.webaccount.PresentationData;

public class AeWebInventoryTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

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
        WebPresentation.stop();
        WebPresentation.leave();
        AeWebInventory.clear();
        WebCatalog.clear();
    }

    @Test
    public void readersShareOneNativeScanAndCoalesceEvenCancellingChanges() throws Exception {
        Fixture fixture = new Fixture();
        IAEFluidStack stack = fixture.stack(7, 0);
        fixture.list.add(stack);
        JsonObject first = fixture.read(new JsonObject());
        assertEquals(
            1,
            first.getAsJsonArray("items")
                .size());
        assertEquals(
            "7",
            first.getAsJsonArray("items")
                .get(0)
                .getAsJsonObject()
                .get("count")
                .getAsString());
        fixture.read(new JsonObject()); // another browser starts at the same network snapshot
        assertEquals(1, fixture.reads);
        IAEFluidStack current = (IAEFluidStack) fixture.list.findPrecise(stack);
        current.setStackSize(Long.MAX_VALUE);
        current.setCraftable(true);
        fixture.state.postChange(
            null,
            Arrays.asList(
                stack.copy()
                    .setStackSize(1),
                stack.copy()
                    .setStackSize(-1)),
            null);
        JsonObject delta = fixture.read(cursor(first));
        assertFalse(
            delta.get("full")
                .getAsBoolean());
        assertEquals(
            1,
            delta.getAsJsonArray("items")
                .size());
        assertEquals(
            Long.toString(Long.MAX_VALUE),
            delta.getAsJsonArray("items")
                .get(0)
                .getAsJsonObject()
                .get("count")
                .getAsString());
        assertEquals(2, fixture.reads);
        assertEquals(
            0,
            fixture.read(cursor(delta))
                .getAsJsonArray("items")
                .size());
        assertEquals("An idle reader must not rescan native storage", 2, fixture.reads);
        current.reset();
        fixture.state.postChange(null, Collections.singletonList(stack), null);
        JsonObject removed = fixture.read(cursor(delta));
        assertEquals(
            1,
            removed.getAsJsonArray("removed")
                .size());
        current.setStackSize(9);
        fixture.state.postChange(null, Collections.singletonList(stack), null);
        JsonObject readded = fixture.read(cursor(delta)); // delete + re-add in one delta page
        assertEquals(
            0,
            readded.getAsJsonArray("removed")
                .size());
        assertEquals(
            "9",
            readded.getAsJsonArray("items")
                .get(0)
                .getAsJsonObject()
                .get("count")
                .getAsString());
        fixture.state.onListUpdate();
        JsonObject reset = fixture.read(cursor(readded));
        assertTrue(
            reset.get("reset")
                .getAsBoolean());
        assertNotEquals(readded.get("epoch"), reset.get("epoch"));
    }

    @Test
    public void boundedFullPagesReplayConcurrentDeletionsAndAdditions() throws Exception {
        Fixture fixture = new Fixture();
        for (int n = 0; n < 600; n++) fixture.list.add(fixture.stack(n + 1, n));
        JsonObject first = fixture.read(new JsonObject()), page = first;
        assertTrue(
            first.get("more")
                .getAsBoolean());
        Map<String, JsonObject> browser = new HashMap<>();
        apply(browser, first);
        IAEFluidStack removed = (IAEFluidStack) fixture.list.findPrecise(fixture.stack(1, 1));
        removed.reset();
        fixture.state.postChange(null, Collections.singletonList(fixture.stack(1, 1)), null);
        IAEFluidStack added = fixture.stack(123, 800);
        fixture.list.add(added);
        fixture.state.postChange(null, Collections.singletonList(added), null);
        while (page.has("cursor")) {
            JsonObject input = cursor(page);
            input.add("cursor", page.get("cursor"));
            input.add("until", page.get("until"));
            page = fixture.read(input);
            assertTrue(
                page.getAsJsonArray("items")
                    .size() <= 256);
            apply(browser, page);
        }
        JsonObject delta = fixture.read(cursor(first));
        apply(browser, delta);
        assertEquals(600, browser.size());
        assertFalse(
            browser.containsKey(
                AeWebServer.describe(fixture.stack(1, 1), 1)
                    .get("key")
                    .getAsString()));
        assertTrue(
            browser.containsKey(
                AeWebServer.describe(added, 123)
                    .get("key")
                    .getAsString()));
    }

    @Test
    public void deltaRoundStopsAtItsCapturedTargetWhileNewChangesKeepArriving() throws Exception {
        Fixture fixture = new Fixture();
        for (int n = 0; n < 600; n++) fixture.list.add(fixture.stack(1, n));
        JsonObject batch = new JsonObject();
        batch.addProperty("batch", "1");
        JsonObject snapshot = fixture.read(batch);
        assertEquals(
            600,
            snapshot.getAsJsonArray("items")
                .size());
        assertFalse(snapshot.has("cursor"));
        for (int n = 0; n < 600; n++) {
            IAEFluidStack stack = (IAEFluidStack) fixture.list.findPrecise(fixture.stack(1, n));
            stack.setStackSize(2);
            fixture.state.postChange(null, Collections.singletonList(stack), null);
        }
        JsonObject page = fixture.read(cursor(snapshot));
        String target = page.get("through")
            .getAsString();
        long next = Long.parseLong(target);
        int requests = 1;
        while (page.get("more")
            .getAsBoolean()) {
            IAEFluidStack stack = (IAEFluidStack) fixture.list.findPrecise(fixture.stack(1, 0));
            stack.setStackSize(++next);
            fixture.state.postChange(null, Collections.singletonList(stack), null);
            JsonObject input = cursor(page);
            input.add("through", page.get("through"));
            input.add("presentationThrough", page.get("presentationThrough"));
            page = fixture.read(input);
            assertEquals(
                target,
                page.get("through")
                    .getAsString());
            assertTrue("A busy network must not extend a round forever", ++requests <= 5);
        }
        assertEquals(
            target,
            page.get("version")
                .getAsString());
        JsonObject later = fixture.read(cursor(page));
        assertFalse(
            later.getAsJsonArray("items")
                .size() == 0);
        assertEquals(
            Long.toString(next),
            later.getAsJsonArray("items")
                .get(0)
                .getAsJsonObject()
                .get("count")
                .getAsString());
    }

    @Test
    public void expiredHistoryResetsWithoutChangingTheLiveEpochOrRescanningIdleStorage() throws Exception {
        Fixture fixture = new Fixture();
        IAEFluidStack stack = fixture.stack(1, 0);
        fixture.list.add(stack);
        JsonObject old = fixture.read(new JsonObject());
        IAEFluidStack stored = (IAEFluidStack) fixture.list.findPrecise(stack);
        for (int n = 0; n < 8200; n++) {
            stored.setStackSize(n + 2);
            fixture.state.postChange(null, Collections.singletonList(stack), null);
            fixture.read(cursor(old));
        }
        int reads = fixture.reads;
        JsonObject reset = fixture.read(cursor(old));
        assertTrue(
            reset.get("reset")
                .getAsBoolean());
        assertEquals(old.get("epoch"), reset.get("epoch"));
        assertEquals(reads, fixture.reads);
        assertEquals(
            "8201",
            reset.getAsJsonArray("items")
                .get(0)
                .getAsJsonObject()
                .get("count")
                .getAsString());
        Field field = AeWebInventory.class.getDeclaredField("history");
        field.setAccessible(true);
        assertEquals(8192, ((Collection<?>) field.get(fixture.state)).size());
    }

    @Test
    public void presentationNotificationsUpdateUnchangedStockWithoutReadingNativeStorageAgain() throws Exception {
        WebPresentation.start(
            temporary.getRoot()
                .toPath());
        long deadline = System.currentTimeMillis() + 5000;
        while (WebPresentation.updates("", 0).version == 0) {
            assertTrue(System.currentTimeMillis() < deadline);
            Thread.sleep(10);
        }
        Fixture fixture = new Fixture();
        IAEFluidStack stack = fixture.stack(9, 0);
        fixture.list.add(stack);
        JsonObject first = fixture.read(new JsonObject());
        String key = first.getAsJsonArray("items")
            .get(0)
            .getAsJsonObject()
            .get("presentationKey")
            .getAsString();
        Field active = WebPresentation.class.getDeclaredField("active");
        active.setAccessible(true);
        Object service = active.get(null);
        Field field = WebPresentation.class.getDeclaredField("cache");
        field.setAccessible(true);
        PresentationCache cache = (PresentationCache) field.get(service);
        cache.putTexts(
            UUID.randomUUID(),
            Collections.singletonList(
                new PresentationCache.Text(
                    key,
                    new PresentationData("电路装配线", Collections.singletonList("后台新中文")),
                    true)));
        Method changed = WebPresentation.class.getDeclaredMethod("changed", String.class);
        changed.setAccessible(true);
        changed.invoke(service, key);
        JsonObject input = cursor(first);
        input.add("presentationEpoch", first.get("presentationEpoch"));
        input.add("presentationVersion", first.get("presentationVersion"));
        JsonObject update = fixture.read(input);
        assertEquals(
            0,
            update.getAsJsonArray("items")
                .size());
        assertEquals(
            "电路装配线",
            update.getAsJsonArray("presentations")
                .get(0)
                .getAsJsonObject()
                .get("name")
                .getAsString());
        assertEquals(1, fixture.reads);
    }

    static JsonObject cursor(JsonObject response) {
        JsonObject input = new JsonObject();
        input.add("epoch", response.get("epoch"));
        input.add("version", response.get("version"));
        return input;
    }

    static void apply(Map<String, JsonObject> rows, JsonObject response) {
        for (JsonElement key : response.getAsJsonArray("removed")) rows.remove(key.getAsString());
        for (JsonElement row : response.getAsJsonArray("items")) rows.put(
            row.getAsJsonObject()
                .get("key")
                .getAsString(),
            row.getAsJsonObject());
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    static class Fixture {

        final AeWebInventory state = new AeWebInventory();
        final Fluid fluid = new Fluid("inventory_test_" + UUID.randomUUID());
        final Map<Integer, Fluid> variants = new HashMap<>();
        final IItemList list;
        int reads;

        Fixture() throws Exception {
            FluidRegistry.registerFluid(fluid);
            IAEStackType type = stack(1, 0).getStackType();
            list = type.createList();
            IMEMonitor monitor = (IMEMonitor) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class[] { IMEMonitor.class },
                (proxy, method, args) -> {
                    if (method.getName()
                        .equals("getStorageList")) {
                        reads++;
                        return list;
                    }
                    throw new AssertionError("Unexpected native mutation: " + method.getName());
                });
            Field field = AeWebInventory.class.getDeclaredField("monitors");
            field.setAccessible(true);
            ((Map) field.get(state)).put(type, monitor);
        }

        IAEFluidStack stack(long count, int variant) {
            Fluid value = variants.computeIfAbsent(variant, n -> {
                Fluid created = new Fluid(fluid.getName() + "_" + n);
                FluidRegistry.registerFluid(created);
                return created;
            });
            return AEFluidStack.create(new FluidStack(value, 1))
                .setStackSize(count);
        }

        JsonObject read(JsonObject input) throws Exception {
            Method refresh = AeWebInventory.class.getDeclaredMethod("refresh", UUID.class);
            refresh.setAccessible(true);
            refresh.invoke(state, UUID.randomUUID());
            Method page = AeWebInventory.class.getDeclaredMethod("page", UUID.class, JsonObject.class);
            page.setAccessible(true);
            return (JsonObject) page.invoke(state, UUID.randomUUID(), input);
        }
    }
}
