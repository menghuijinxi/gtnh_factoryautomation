package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;

import org.junit.Test;

import com.google.gson.JsonObject;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.portprobe.api.web.WebCatalog;

public class AeWebReadTest {

    @SuppressWarnings("unchecked")
    @Test
    public void nativeStorageScanUsesReturnedListAndDoesNotExtractOrModifyStacks() {
        IAEItemStack external = stack(ToolBagTestItems.ordinary(7), 7);
        IItemList<IAEItemStack> returned = list(external), empty = list(null);
        appeng.api.storage.data.IAEStackType<?> type = (appeng.api.storage.data.IAEStackType<?>) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class[] { appeng.api.storage.data.IAEStackType.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("createList")) return empty;
                throw new AssertionError(method.getName());
            });
        IMEMonitor<IAEItemStack> monitor = (IMEMonitor<IAEItemStack>) Proxy
            .newProxyInstance(getClass().getClassLoader(), new Class[] { IMEMonitor.class }, (proxy, method, args) -> {
                if (method.getName()
                    .equals("getStackType")) return type;
                if (method.getName()
                    .equals("getAvailableItems")) {
                    assertNotSame(returned, args[0]);
                    assertTrue(((IItemList<?>) args[0]).isEmpty());
                    return returned;
                }
                throw new AssertionError("Unexpected mutation or stale cache read: " + method.getName());
            });
        List<IAEStack<?>> rows = new ArrayList<>();
        AeWebServer.collectStorage(monitor, rows);
        assertEquals(1, rows.size());
        assertEquals(
            7,
            rows.get(0)
                .getStackSize());
        assertEquals(7, external.getStackSize());
    }

    @Test
    public void gameStartedCpuTasksExposeBothDirectionsWithRemainingCounts() throws Exception {
        ItemStack raw = ToolBagTestItems.ordinary(1), intermediate = ToolBagTestItems.ordinary(1),
            output = ToolBagTestItems.ordinary(1), encoded = ToolBagTestItems.ordinary(1);
        ICraftingPatternDetails first = pattern(raw, intermediate, encoded, 2);
        ICraftingPatternDetails second = pattern(intermediate, output, encoded, 3);
        Map<ICraftingPatternDetails, CraftingCPUCluster.TaskProgress> tasks = new LinkedHashMap<>();
        tasks.put(first, progress(4));
        tasks.put(second, progress(5));
        CraftingCPUCluster cpu = allocate(CraftingCPUCluster.class);
        java.lang.reflect.Field field = CraftingCPUCluster.class.getDeclaredField("tasks");
        field.setAccessible(true);
        field.set(cpu, tasks);
        JsonObject graph = AeWebChain.remaining(cpu);
        assertEquals(
            "remaining",
            graph.get("mode")
                .getAsString());
        assertFalse(
            graph.get("complete")
                .getAsBoolean());
        assertEquals(
            3,
            graph.getAsJsonArray("nodes")
                .size());
        assertEquals(
            2,
            graph.getAsJsonArray("edges")
                .size());
        JsonObject in = graph.getAsJsonArray("edges")
            .get(0)
            .getAsJsonObject(),
            out = graph.getAsJsonArray("edges")
                .get(1)
                .getAsJsonObject();
        assertEquals(
            WebCatalog.key(intermediate),
            in.get("to")
                .getAsString());
        assertEquals(
            WebCatalog.key(intermediate),
            out.get("from")
                .getAsString());
        assertEquals(
            "8",
            in.get("amount")
                .getAsString());
        assertEquals(
            "15",
            out.get("amount")
                .getAsString());
        assertEquals(2, tasks.size());
    }

    private static ICraftingPatternDetails pattern(ItemStack in, ItemStack out, ItemStack encoded, int count) {
        IAEItemStack input = stack(in, count), output = stack(out, 1);
        return (ICraftingPatternDetails) Proxy.newProxyInstance(
            AeWebReadTest.class.getClassLoader(),
            new Class[] { ICraftingPatternDetails.class },
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getPattern":
                        return encoded;
                    case "getCondensedAEInputs":
                        return new IAEStack<?>[] { input };
                    case "getCondensedAEOutputs":
                        return new IAEStack<?>[] { output };
                    case "hashCode":
                        return System.identityHashCode(proxy);
                    case "equals":
                        return proxy == args[0];
                    default:
                        throw new AssertionError(method.getName());
                }
            });
    }

    @SuppressWarnings("unchecked")
    private static IItemList<IAEItemStack> list(IAEItemStack stack) {
        return (IItemList<IAEItemStack>) Proxy.newProxyInstance(
            AeWebReadTest.class.getClassLoader(),
            new Class[] { IItemList.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("isEmpty")) return stack == null;
                if (method.getName()
                    .equals("iterator"))
                    return (stack == null ? java.util.Collections.<IAEItemStack>emptyList()
                        : java.util.Collections.singletonList(stack)).iterator();
                throw new AssertionError(method.getName());
            });
    }

    private static IAEItemStack stack(ItemStack stack, long count) {
        return (IAEItemStack) Proxy.newProxyInstance(
            AeWebReadTest.class.getClassLoader(),
            new Class[] { IAEItemStack.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("getStackSize")) return count;
                if (method.getName()
                    .equals("getItemStack")) return stack;
                throw new AssertionError(method.getName());
            });
    }

    private static CraftingCPUCluster.TaskProgress progress(long value) throws Exception {
        CraftingCPUCluster.TaskProgress progress = allocate(CraftingCPUCluster.TaskProgress.class);
        java.lang.reflect.Field field = CraftingCPUCluster.TaskProgress.class.getDeclaredField("value");
        field.setAccessible(true);
        field.setLong(progress, value);
        return progress;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field.get(null), type));
    }
}
