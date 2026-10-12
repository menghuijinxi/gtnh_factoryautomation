package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

import net.minecraft.item.ItemStack;

import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.networking.crafting.ICraftingJob;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class BlueprintCraftingTest {

    @BeforeClass
    public static void setup() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
    }

    @Test
    public void reviewCalculatesAllExactShortagesAsOneJobWithoutSubmitting() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 72);
        bill.add(ToolBagTestItems.ordinary(1), 2);
        bill.entries.get(0).available = 50;
        bill.entries.get(1).available = 1;
        Port port = new Port(bill);
        BlueprintCrafting.Review review = new BlueprintCrafting.Review("machine", bill, port);
        Future<ICraftingJob> future = review.prepare();
        assertSame(port.future, future);
        assertEquals(1, port.calculations.size());
        assertEquals(
            22,
            port.calculations.get(0)
                .get(0).stackSize);
        assertEquals(
            1,
            port.calculations.get(0)
                .get(1).stackSize);
        assertFalse(future.isDone());
        review.validateConfirmation();
        assertEquals(1, port.calculations.size());
    }

    @Test
    public void missingPatternsStillReachTheNativeCalculationAndItsMissingItemsView() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 10);
        bill.add(ToolBagTestItems.ordinary(1), 5);
        Port port = new Port(bill);
        // The port intentionally offers no craftability filter or submission operation.
        BlueprintCrafting.Review review = new BlueprintCrafting.Review("machine", bill, port);
        assertNotNull(review.prepare());
        assertEquals(
            2,
            port.calculations.get(0)
                .size());
    }

    @Test
    public void cancelingTheReviewFutureHasNoBackgroundTaskToRetryOrSubmit() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 10);
        Port port = new Port(bill);
        Future<ICraftingJob> future = new BlueprintCrafting.Review("machine", bill, port).prepare();
        assertTrue(future.cancel(true));
        assertTrue(future.isCancelled());
        assertEquals(1, port.calculations.size());
    }

    @Test
    public void arrivingMaterialsRejectAStaleConfirmationInsteadOfSilentlyRecalculatingOrStarting() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 72);
        bill.entries.get(0).available = 50;
        Port port = new Port(bill);
        BlueprintCrafting.Review review = new BlueprintCrafting.Review("machine", bill, port);
        review.prepare();
        port.available.put(bill.entries.get(0).item.getItem(), 65);
        assertError("changed", review::validateConfirmation);
        assertEquals(1, port.calculations.size());
        assertEquals(
            22,
            port.calculations.get(0)
                .get(0).stackSize);
    }

    @Test
    public void losingPreviouslySufficientMaterialsAlsoRejectsTheConfirmation() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 10);
        bill.add(ToolBagTestItems.ordinary(1), 5);
        bill.entries.get(1).available = 5;
        Port port = new Port(bill);
        BlueprintCrafting.Review review = new BlueprintCrafting.Review("machine", bill, port);
        review.prepare();
        assertEquals(
            1,
            port.calculations.get(0)
                .size());
        port.available.put(bill.entries.get(1).item.getItem(), 0);
        assertError("changed", review::validateConfirmation);
    }

    @Test
    public void permissionsAreRecheckedWhenTheUserConfirms() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 10);
        Port port = new Port(bill);
        BlueprintCrafting.Review review = new BlueprintCrafting.Review("machine", bill, port);
        review.prepare();
        port.allowed = false;
        assertError("permission", review::validateConfirmation);
        port.allowed = true;
        review.validateConfirmation();
    }

    @Test
    public void materialsArrivingBeforeOpeningAvoidAnEmptyCraftingJob() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 10);
        Port port = new Port(bill);
        port.available.put(bill.entries.get(0).item.getItem(), 10);
        assertNull(new BlueprintCrafting.Review("machine", bill, port).prepare());
        assertTrue(port.calculations.isEmpty());
    }

    private static void assertError(String key, Runnable action) {
        try {
            action.run();
            fail("Expected " + key);
        } catch (IllegalArgumentException failure) {
            assertEquals("factoryautomation.blueprint.craft_" + key, failure.getMessage());
        }
    }

    private static final class Port implements BlueprintCrafting.Port {

        final List<List<ItemStack>> calculations = new ArrayList<>();
        final Map<net.minecraft.item.Item, Integer> available = new HashMap<>();
        CompletableFuture<ICraftingJob> future;
        boolean allowed = true;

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
        public Future<ICraftingJob> begin(String name, List<ItemStack> materials) {
            calculations.add(new ArrayList<>(materials));
            return future = new CompletableFuture<>();
        }
    }
}
