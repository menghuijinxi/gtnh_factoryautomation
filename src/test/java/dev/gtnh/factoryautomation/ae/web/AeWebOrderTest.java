package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.JsonObject;

import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.util.CraftCompleteListener;
import appeng.core.AEConfig;
import appeng.core.features.AEFeature;
import appeng.crafting.CraftingLink;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.cluster.implementations.CraftingCpuDiagnostics;

public class AeWebOrderTest {

    private AEConfig previousConfig;

    @Before
    public void setup() throws Exception {
        AeWebOrders.clear();
        previousConfig = AEConfig.instance;
        AEConfig.instance = allocate(AEConfig.class);
        field(AEConfig.class, "featureFlags").set(AEConfig.instance, java.util.EnumSet.noneOf(AEFeature.class));
    }

    @After
    public void cleanup() {
        AeWebOrders.clear();
        AEConfig.instance = previousConfig;
    }

    @Test
    public void nativeStandaloneCompletionCallbackEndsOrderAlthoughLinkNeverReportsDone() throws Exception {
        TestCpu cpu = cpu();
        AeWebOrders.Order order = running(cpu);
        CraftingLink link = (CraftingLink) order.link;
        AeWebOrders.watch(order);
        cpu.complete(); // Invoke this AE version's real completeJob(), not a fake isDone() flag.
        assertFalse(link.isDone());
        assertNull(cpu.getLastCraftingLink());
        assertEquals("completed", AeWebOrders.value(order.data, "status"));
        assertEquals("0", AeWebOrders.value(order.data, "remaining"));
        assertFalse(AeWebOrders.taskMatches(AeWebOrders.value(order.data, "status"), "active"));
        assertTrue(AeWebOrders.taskMatches(AeWebOrders.value(order.data, "status"), "all"));
        assertNull(order.link);
        assertNull(order.cpu);
        assertNull(order.plan);
    }

    @Test
    public void standaloneCompletionIsAlsoDetectedWithoutListener() throws Exception {
        TestCpu cpu = cpu();
        AeWebOrders.Order order = running(cpu);
        cpu.complete();
        assertFalse(order.link.isDone());
        AeWebOrders.observe(order);
        assertEquals("completed", AeWebOrders.value(order.data, "status"));
    }

    @Test
    public void idleCpuWithItsOriginalLinkDoesNotProveCompletion() throws Exception {
        TestCpu cpu = cpu();
        AeWebOrders.Order order = running(cpu);
        cpu.busy = false;
        AeWebOrders.observe(order);
        assertEquals("running", AeWebOrders.value(order.data, "status"));
        assertTrue(AeWebOrders.tracksCpu(order));
    }

    @Test
    public void nativeCancellationWinsOverIdleCpuFallback() throws Exception {
        TestCpu cpu = cpu();
        AeWebOrders.Order order = running(cpu);
        order.link.cancel();
        cpu.link(null);
        cpu.busy = false;
        AeWebOrders.observe(order);
        assertEquals("cancelled", AeWebOrders.value(order.data, "status"));
        assertFalse(AeWebOrders.tracksCpu(order));
    }

    @Test
    public void cancelledCallbackCannotBeOverwrittenByLateCompletion() throws Exception {
        TestCpu cpu = cpu();
        AeWebOrders.Order order = running(cpu);
        AeWebOrders.watch(order);
        cpu.cancelListener();
        cpu.complete();
        assertEquals("cancelled", AeWebOrders.value(order.data, "status"));
        assertNull(order.cpu);
    }

    @Test
    public void reusedCpuCannotBeAttributedToOrControlledByOldOrder() throws Exception {
        TestCpu cpu = cpu();
        AeWebOrders.Order order = running(cpu);
        cpu.link(link(cpu, "different-craft"));
        assertFalse(AeWebOrders.tracksCpu(order));
        AeWebOrders.observe(order);
        assertEquals("unknown", AeWebOrders.value(order.data, "status"));
        assertNull(order.link);
        assertNull(order.cpu);
    }

    @Test
    public void persistedListenerContainsOnlyIdsAndRejectsDifferentCraftId() throws Exception {
        TestCpu cpu = cpu();
        AeWebOrders.Order order = running(cpu);
        AeWebOrders.watch(order);
        // Order.plan is deliberately non-serializable. Serializing AE's listener must still succeed.
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (java.io.ObjectOutputStream out = new java.io.ObjectOutputStream(bytes)) {
            out.writeObject(cpu.listener());
        }
        CraftCompleteListener restored;
        try (java.io.ObjectInputStream in = new java.io.ObjectInputStream(
            new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
            restored = (CraftCompleteListener) in.readObject();
        }
        order.data.addProperty("link", "different-craft");
        restored.apply(null, 1, 25);
        assertEquals("running", AeWebOrders.value(order.data, "status"));
        order.data.addProperty("link", order.link.getCraftingID());
        restored.apply(null, 1, 25);
        assertEquals("completed", AeWebOrders.value(order.data, "status"));
        assertEquals("25", AeWebOrders.value(order.data, "elapsed"));
    }

    @SuppressWarnings("unchecked")
    private static AeWebOrders.Order running(TestCpu cpu) throws Exception {
        AeWebOrders.Order order = new AeWebOrders.Order();
        order.data = new JsonObject();
        order.data.addProperty("id", "test-order");
        order.data.addProperty("status", "running");
        order.plan = new AeWebOrders.Plan();
        order.cpu = cpu;
        order.link = link(cpu, "test-craft");
        order.data.addProperty("link", order.link.getCraftingID());
        cpu.link(order.link);
        cpu.busy = true;
        ((Map<String, AeWebOrders.Order>) field(AeWebOrders.class, "orders").get(null)).put("test-order", order);
        return order;
    }

    private static CraftingLink link(TestCpu cpu, String id) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("CraftID", id);
        tag.setBoolean("standalone", true);
        tag.setBoolean("req", false);
        return new CraftingLink(tag, cpu);
    }

    private static TestCpu cpu() throws Exception {
        TestCpu cpu = allocate(TestCpu.class);
        field(CraftingCPUCluster.class, "craftCompleteListeners").set(cpu, new java.util.ArrayList<>());
        field(CraftingCPUCluster.class, "craftCancelListeners").set(cpu, new java.util.ArrayList<>());
        field(CraftingCPUCluster.class, "craftUpdateListeners").set(cpu, new java.util.ArrayList<>());
        field(CraftingCPUCluster.class, "playersFollowingCurrentCraft").set(cpu, new java.util.ArrayList<>());
        field(CraftingCPUCluster.class, "diagnostics").set(cpu, new CraftingCpuDiagnostics());
        field(CraftingCPUCluster.class, "finalOutput").set(cpu, allocate(CraftingCPUCluster.finalOutput.class));
        return cpu;
    }

    private static final class TestCpu extends CraftingCPUCluster {

        private boolean busy;

        private TestCpu() {
            super(null, null);
        }

        @Override
        public boolean isBusy() {
            return busy;
        }

        @Override
        protected boolean hasRemainingTasks() {
            return false;
        }

        @Override
        protected java.util.List<CraftCompleteListener> initializeDefaultOnCompleteListener() {
            return new java.util.ArrayList<>();
        }

        void link(ICraftingLink link) {
            myLastLink = link;
        }

        void complete() {
            completeJob();
            busy = false;
        }

        void cancelListener() {
            craftCancelListeners.forEach(Runnable::run);
        }

        CraftCompleteListener listener() {
            return craftCompleteListeners.get(0);
        }
    }

    private static java.lang.reflect.Field field(Class<?> type, String name) throws Exception {
        java.lang.reflect.Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field(unsafe, "theUnsafe").get(null), type));
    }

    @Test
    public void activeTaskFilterKeepsPausedPendingAndUnconfirmedOrders() {
        for (String status : new String[] { "running", "paused", "pending", "unknown" })
            assertTrue(status, AeWebOrders.taskMatches(status, "active"));
        for (String status : new String[] { "completed", "cancelled", "failed" })
            assertFalse(status, AeWebOrders.taskMatches(status, "active"));
        assertTrue(AeWebOrders.taskMatches("failed", "all"));
    }

    @Test
    public void materialFiltersUseWorkRemainingRatherThanAvailableStock() {
        JsonObject material = new JsonObject();
        material.addProperty("stored", "9223372036854775807");
        material.addProperty("pending", "96");
        material.addProperty("active", "16");
        material.addProperty("unfinished", true);
        assertTrue(AeWebOrders.materialMatches(material, "pending"));
        assertTrue(AeWebOrders.materialMatches(material, "active"));
        assertFalse(AeWebOrders.materialMatches(material, "completed"));
        material.addProperty("pending", "0");
        material.addProperty("active", "0");
        material.addProperty("unfinished", false);
        assertTrue(AeWebOrders.materialMatches(material, "completed"));
        assertFalse(AeWebOrders.materialMatches(material, "pending"));
        assertFalse(AeWebOrders.materialMatches(material, "active"));
    }

    @Test
    public void playerOrdersRejectMachineOnlyCpuEvenWhenExplicitlySelected() throws Exception {
        AeWebOrders.Plan plan = new AeWebOrders.Plan();
        plan.job = (appeng.api.networking.crafting.ICraftingJob) java.lang.reflect.Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class[] { appeng.api.networking.crafting.ICraftingJob.class },
            (proxy, method, args) -> method.getName()
                .equals("getByteTotal") ? 1L
                    : method.getName()
                        .equals("supportsCPUCluster") ? true : null);
        appeng.api.networking.crafting.ICraftingCPU cpu = (appeng.api.networking.crafting.ICraftingCPU) java.lang.reflect.Proxy
            .newProxyInstance(
                getClass().getClassLoader(),
                new Class[] { appeng.api.networking.crafting.ICraftingCPU.class },
                (proxy, method, args) -> {
                    if (method.getName()
                        .equals("getCraftingAllowMode")) return appeng.api.config.CraftingAllow.ONLY_NONPLAYER;
                    if (method.getName()
                        .equals("isBusy")) return false;
                    if (method.getName()
                        .equals("getAvailableStorage")) return 1024L;
                    return null;
                });
        java.lang.reflect.Method validate = AeWebOrders.class.getDeclaredMethod(
            "validateCpu",
            AeWebOrders.Plan.class,
            appeng.api.networking.crafting.ICraftingCPU.class);
        validate.setAccessible(true);
        try {
            validate.invoke(null, plan, cpu);
            fail("Machine-only CPU accepted");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            assertEquals(
                "cpu_unavailable",
                expected.getCause()
                    .getMessage());
        }
    }

    @Test
    public void failedDurableIntentNeverInvokesAeSubmission() throws Exception {
        AeWebOrders.clear();
        AeWebOrders.Order order = new AeWebOrders.Order();
        order.data = new JsonObject();
        order.data.addProperty("id", "test");
        order.data.addProperty("status", "pending");
        // No plan or CPU is provided: reaching AE would dereference the plan and become submit_failed.
        order.durable = new CompletableFuture<>();
        order.durable.completeExceptionally(new java.io.IOException("disk full"));
        java.lang.reflect.Field field = AeWebOrders.class.getDeclaredField("orders");
        field.setAccessible(true);
        ((Map<String, AeWebOrders.Order>) field.get(null)).put("test", order);
        AeWebOrders.tick();
        assertEquals(
            "failed",
            order.data.get("status")
                .getAsString());
        assertNull(order.link);
        assertEquals(
            "order_log_failed",
            order.data.get("error")
                .getAsString());
        assertNull(order.durable);
        AeWebOrders.clear();
    }
}
