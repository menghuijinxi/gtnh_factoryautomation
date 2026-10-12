package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.junit.Test;

import com.google.gson.JsonObject;

public class AeWebOrderTest {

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
