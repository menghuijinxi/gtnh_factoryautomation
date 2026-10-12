package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.crafting.ICraftingLink;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class BlueprintCraftingTest {

    @BeforeClass
    public static void setup() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
    }

    @Test
    public void differentShortagesUseExactlyOneCombinedCalculationAndSubmission() {
        BlueprintBill bill = new BlueprintBill();
        ItemStack first = ToolBagTestItems.ordinary(1), second = ToolBagTestItems.ordinary(1);
        bill.add(first, 72);
        bill.add(second, 2);
        bill.entries.get(0).available = 50;
        bill.entries.get(1).available = 1;
        Port port = new Port(bill);
        BlueprintCrafting.Batch batch = new BlueprintCrafting.Batch("id", "machine", bill, port);
        batch.tick();
        assertEquals(1, port.calculations.size());
        assertEquals(
            22,
            port.calculations.get(0)
                .get(0).stackSize);
        assertEquals(
            1,
            port.calculations.get(0)
                .get(1).stackSize);
        assertEquals(0, port.submissions);
        port.future.complete(job(false));
        batch.tick();
        assertEquals(1, port.submissions);
        assertEquals("running", summary(batch).getString("craftStatus"));
        for (int i = 0; i < 10; i++) batch.tick();
        assertEquals(1, port.submissions);
        port.done = true;
        batch.tick();
        assertFalse(batch.active());
        assertEquals("complete", summary(batch).getString("craftStatus"));
    }

    @Test
    public void newlyArrivedItemsInvalidateWaitingPlanAndOnlyRemainingItemsAreRecalculated() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 72);
        bill.entries.get(0).available = 50;
        Port port = new Port(bill);
        port.cpuAvailable = false;
        BlueprintCrafting.Batch batch = new BlueprintCrafting.Batch("id", "machine", bill, port);
        batch.tick();
        port.future.complete(job(false));
        batch.tick();
        assertEquals("waiting_cpu", summary(batch).getString("craftStatus"));
        port.available.put(bill.entries.get(0).item.getItem(), 65);
        port.cpuAvailable = true;
        batch.tick();
        assertEquals(0, port.submissions);
        batch.tick();
        assertEquals(2, port.calculations.size());
        assertEquals(
            7,
            port.calculations.get(1)
                .get(0).stackSize);
        port.future.complete(job(false));
        batch.tick();
        assertEquals(1, port.submissions);
    }

    @Test
    public void missingPatternsAndMissingIngredientsDoNotStartPartialJobs() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 10);
        bill.add(ToolBagTestItems.ordinary(1), 5);
        Port port = new Port(bill);
        port.uncraftable = bill.entries.get(1).item;
        BlueprintCrafting.Batch batch = new BlueprintCrafting.Batch("id", "machine", bill, port);
        batch.tick();
        assertFalse(batch.active());
        assertTrue(port.calculations.isEmpty());
        assertEquals(
            "no_pattern",
            summary(batch).getTagList("craftRows", 10)
                .getCompoundTagAt(1)
                .getString("reason"));
        port.uncraftable = null;
        batch = new BlueprintCrafting.Batch("id", "machine", bill, port);
        batch.tick();
        port.future.complete(job(true));
        batch.tick();
        assertFalse(batch.active());
        assertEquals(0, port.submissions);
        assertEquals(
            "ingredients",
            summary(batch).getTagList("craftRows", 10)
                .getCompoundTagAt(0)
                .getString("reason"));
    }

    @Test
    public void permissionIsRecheckedBeforeSubmittingButCommittedJobSurvivesClosingTheTool() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 10);
        Port port = new Port(bill);
        BlueprintCrafting.Batch batch = new BlueprintCrafting.Batch("id", "machine", bill, port);
        batch.tick();
        port.future.complete(job(false));
        port.allowed = false;
        batch.tick();
        assertEquals(0, port.submissions);
        assertEquals("permission", summary(batch).getString("craftStatus"));
        port.allowed = true;
        batch.tick();
        assertEquals(1, port.submissions);
        port.allowed = false;
        port.done = true;
        batch.tick();
        assertFalse(batch.active());
    }

    private static NBTTagCompound summary(BlueprintCrafting.Batch batch) {
        NBTTagCompound result = new NBTTagCompound();
        batch.write(result);
        return result;
    }

    private static ICraftingJob job(boolean simulation) {
        return (ICraftingJob) Proxy.newProxyInstance(
            BlueprintCraftingTest.class.getClassLoader(),
            new Class<?>[] { ICraftingJob.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("isSimulation")) return simulation;
                if (method.getName()
                    .equals("getErrorMessage")) return "";
                return null;
            });
    }

    private static final class Port implements BlueprintCrafting.Port {

        final List<List<ItemStack>> calculations = new ArrayList<>();
        final Map<net.minecraft.item.Item, Integer> available = new HashMap<>();
        CompletableFuture<ICraftingJob> future;
        ItemStack uncraftable;
        boolean cpuAvailable = true, allowed = true, done;
        int submissions;

        Port(BlueprintBill bill) {
            for (BlueprintBill.Entry entry : bill.entries) available.put(entry.item.getItem(), entry.available);
        }

        @Override
        public void validate() {
            if (!allowed) throw new IllegalArgumentException("factoryautomation.blueprint.craft_permission");
        }

        @Override
        public int shortage(BlueprintCrafting.Request request) {
            return Math.max(0, request.required - available.get(request.item.getItem()));
        }

        @Override
        public boolean craftable(BlueprintCrafting.Request request) {
            return !BlueprintState.matches(request.item, uncraftable);
        }

        @Override
        public Future<ICraftingJob> begin(String name, List<ItemStack> materials) {
            calculations.add(new ArrayList<>(materials));
            return future = new CompletableFuture<>();
        }

        @Override
        public ICraftingLink submit(ICraftingJob job) {
            if (!cpuAvailable) return null;
            submissions++;
            return (ICraftingLink) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { ICraftingLink.class },
                (proxy, method, args) -> method.getName()
                    .equals("isDone") ? done : false);
        }
    }
}
