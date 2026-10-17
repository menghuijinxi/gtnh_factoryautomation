package dev.gtnh.factoryautomation.assembly;

import static org.junit.Assert.*;

import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;

/** Real GT ingredient matching/stacks and NBT; no claim to simulate a running AE crafting CPU. */
public class AssemblyMaterialTest {

    private static Item part, circuit, wafer, output;
    private static Fluid solder;
    private final UUID master = UUID.randomUUID(), line = UUID.randomUUID(), source = UUID.randomUUID(),
        pattern = UUID.randomUUID(), network = UUID.randomUUID();

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
        part = ToolBagTestItems.register(new Item());
        circuit = ToolBagTestItems.register(new Item());
        wafer = ToolBagTestItems.register(new Item());
        output = ToolBagTestItems.register(new Item());
        solder = new Fluid("factoryassembly_test_solder");
        FluidRegistry.registerFluid(solder);
    }

    @AfterClass
    public static void restore() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    private static RecipeAssemblyLine recipe() {
        // Four separate circuit positions and two separate wafer positions are intentional.
        ItemStack[] items = { new ItemStack(part, 32), new ItemStack(circuit), new ItemStack(circuit),
            new ItemStack(circuit), new ItemStack(circuit), new ItemStack(wafer, 64), new ItemStack(wafer, 64) };
        RecipeAssemblyLine recipe = new RecipeAssemblyLine(
            new ItemStack(part),
            1,
            1,
            items,
            new FluidStack[] { new FluidStack(solder, 100) },
            new ItemStack(output),
            2000,
            200000,
            new ItemStack[items.length][]);
        recipe.setPersistentHash(81234);
        return recipe;
    }

    private static ItemStack[] stock(int count) {
        return new ItemStack[] { new ItemStack(part, 32 * count), new ItemStack(circuit, 4 * count),
            new ItemStack(wafer, 128 * count) };
    }

    private static FluidStack[] fluids(int count) {
        return new FluidStack[] { new FluidStack(solder, 100 * count) };
    }

    private AssemblyLedger.Ticket ticket(int count) {
        AssemblyPlan plan = AssemblyPlan.create(recipe(), stock(count), fluids(count), count);
        assertNotNull(plan);
        return new AssemblyLedger.Ticket(
            master,
            line,
            source,
            pattern,
            network,
            81234,
            count,
            plan.stages,
            plan.fluids);
    }

    @Test
    public void duplicateInputsAreSummedBeforeAnyWithdrawal() {
        ItemStack[] stock = stock(8);
        FluidStack[] fluid = fluids(8);
        assertEquals(8, AssemblyPlan.maximum(recipe(), stock, fluid, 100));
        AssemblyPlan plan = AssemblyPlan.create(recipe(), stock, fluid, 8);
        assertEquals(32, stock[1].stackSize);
        plan.withdraw(stock, fluid);
        for (ItemStack item : stock) assertEquals(0, item.stackSize);
        assertEquals(0, fluid[0].amount);
        for (int i = 1; i < 5; i++) assertEquals(8, plan.stages[i].stackSize);
        assertEquals(512, plan.stages[5].stackSize);
    }

    @Test
    public void incompleteRecipeDoesNotTakeEvenTheFirstIngredient() {
        ItemStack[] items = stock(8);
        items[1].stackSize = 31;
        assertNull(AssemblyPlan.create(recipe(), items, fluids(8), 8));
        assertEquals(256, items[0].stackSize);
        assertEquals(7, AssemblyPlan.maximum(recipe(), items, fluids(8), 8));
        assertNull(AssemblyPlan.create(recipe(), stock(1), new FluidStack[0], 1));
    }

    @Test
    public void equalItemsSplitAcrossCacheStacksAreCombined() {
        ItemStack[] items = { new ItemStack(part, 32), new ItemStack(circuit, 2), new ItemStack(circuit, 2),
            new ItemStack(wafer, 64), new ItemStack(wafer, 64) };
        AssemblyPlan plan = AssemblyPlan.create(recipe(), items, fluids(1), 1);
        assertNotNull(plan);
        plan.withdraw(items, fluids(1));
        for (ItemStack item : items) assertEquals(0, item.stackSize);
    }

    @Test
    public void taggedFluidsAreNotInterchangeable() {
        FluidStack[] fluid = fluids(1);
        fluid[0].tag = new NBTTagCompound();
        fluid[0].tag.setString("grade", "other");
        assertNull(AssemblyPlan.create(recipe(), stock(1), fluid, 1));
    }

    @Test
    public void removingPatternRefundsFiveUnstartedRoundsAndKeepsThirdRoundsFutureStages() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket[] rounds = new AssemblyLedger.Ticket[8];
        for (int i = 0; i < rounds.length; i++) {
            rounds[i] = ticket(1);
            ledger.add(rounds[i]);
        }
        for (int i = 0; i < 2; i++) {
            for (int s = 0; s < 7; s++) assertTrue(rounds[i].consume(s));
            ledger.complete(rounds[i].id);
        }
        assertTrue(rounds[2].consume(0));
        assertTrue(rounds[2].consume(1));
        ledger.cancelPattern(source, pattern);
        assertEquals(
            1,
            ledger.tickets()
                .size());
        assertNotNull(ledger.get(rounds[2].id));
        AssemblyStacks refund = ledger.refunds()
            .get(network);
        assertEquals(32 * 5, amount(refund, part));
        assertEquals(4 * 5, amount(refund, circuit));
        assertEquals(128 * 5, amount(refund, wafer));
        assertEquals(500, refund.fluids.get(0).amount);
        for (int s = 2; s < 7; s++) assertTrue(rounds[2].consume(s));
        ledger.complete(rounds[2].id);
        assertTrue(
            ledger.tickets()
                .isEmpty());
    }

    @Test
    public void oneNativeBatchOfEightCannotBePartiallyRefundedAfterStarting() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket batch = ticket(8);
        ledger.add(batch);
        assertTrue(batch.consume(0));
        ledger.cancelPattern(source, pattern);
        assertTrue(
            ledger.refunds()
                .isEmpty());
        assertEquals(8, batch.parallel);
        assertEquals(512, batch.item(5).stackSize);
        assertNull(batch.fluid(0));
    }

    @Test
    public void duplicateAndOutOfOrderStageCallsNeverConsumeAgain() {
        AssemblyLedger.Ticket ticket = ticket(1);
        assertFalse(ticket.consume(1));
        assertTrue(ticket.consume(0));
        assertFalse(ticket.consume(0));
        assertFalse(ticket.consume(2));
        assertEquals(1, ticket.nextStage());
        assertNotNull(ticket.item(1));
    }

    @Test
    public void nativeBatchRoundingReturnsUnstartedRemainderWithoutDuplicating() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket batch = ticket(8);
        ledger.add(batch);
        AssemblyLedger.Ticket rest = batch.split(3);
        ledger.add(rest);
        assertEquals(3, batch.parallel);
        assertEquals(5, rest.parallel);
        assertTrue(batch.consume(0));
        ledger.cancelPattern(source, pattern);
        assertEquals(
            160,
            amount(
                ledger.refunds()
                    .get(network),
                part));
        assertNotNull(ledger.get(batch.id));
    }

    @Test
    public void saveReloadKeepsStartedStagesLargeCountsAndPendingRefunds() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket batch = ticket(1000);
        ledger.add(batch);
        assertTrue(batch.consume(0));
        assertTrue(batch.consume(1));
        AssemblyStacks pending = new AssemblyStacks();
        ItemStack tagged = new ItemStack(part, 70000);
        tagged.stackTagCompound = new NBTTagCompound();
        tagged.stackTagCompound.setString("owner", "source");
        pending.add(tagged);
        ledger.refund(network, pending);
        AssemblyLedger restored = AssemblyLedger.load(ledger.save());
        AssemblyLedger.Ticket loaded = restored.get(batch.id);
        assertEquals(2, loaded.nextStage());
        assertEquals(64000, loaded.item(5).stackSize);
        assertEquals(
            70000,
            restored.refunds()
                .get(network).items.get(0).stackSize);
        assertEquals(
            "source",
            restored.refunds()
                .get(network).items.get(0).stackTagCompound.getString("owner"));
        assertFalse(loaded.consume(1));
        for (int s = 2; s < 7; s++) assertTrue(loaded.consume(s));
        restored.complete(loaded.id);
    }

    @Test
    public void thirtyTwoLinesShareAStoreWithoutSharingReservations() {
        AssemblyLedger ledger = new AssemblyLedger();
        for (int i = 0; i < 32; i++) {
            AssemblyPlan plan = AssemblyPlan.create(recipe(), stock(8), fluids(8), 8);
            AssemblyLedger.Ticket batch = new AssemblyLedger.Ticket(
                master,
                UUID.randomUUID(),
                source,
                pattern,
                network,
                81234,
                8,
                plan.stages,
                plan.fluids);
            ledger.add(batch);
        }
        for (AssemblyLedger.Ticket batch : ledger.tickets()) {
            for (int s = 0; s < 7; s++) assertTrue(batch.consume(s));
            ledger.complete(batch.id);
        }
        assertTrue(
            ledger.tickets()
                .isEmpty());
        assertTrue(
            ledger.refunds()
                .isEmpty());
    }

    @Test
    public void failedProbeRestoresUnstartedCustodyWithoutCreatingAnAeRefund() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket ticket = ticket(8);
        ledger.add(ticket);
        AssemblyStacks restored = ledger.takeUnstarted(ticket.id);
        assertNotNull(restored);
        assertEquals(256, amount(restored, part));
        assertTrue(
            ledger.refunds()
                .isEmpty());
        assertNull(ledger.takeUnstarted(ticket.id));
        AssemblyLedger.Ticket started = ticket(1);
        ledger.add(started);
        assertTrue(started.consume(0));
        assertNull(ledger.takeUnstarted(started.id));
        assertNotNull(ledger.get(started.id));
    }

    @Test
    public void stoppedLineReturnsOnlyUnconsumedStagesAndKeepsOtherLinesRunning() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket started = ticket(3);
        AssemblyLedger.Ticket waiting = ticket(5);
        AssemblyPlan otherPlan = AssemblyPlan.create(recipe(), stock(1), fluids(1), 1);
        AssemblyLedger.Ticket other = new AssemblyLedger.Ticket(
            master,
            UUID.randomUUID(),
            source,
            pattern,
            network,
            81234,
            1,
            otherPlan.stages,
            otherPlan.fluids);
        ledger.add(started);
        ledger.add(waiting);
        ledger.add(other);
        assertTrue(started.consume(0));
        assertTrue(started.consume(1));
        ledger.abortLine(line);
        ledger.abortLine(line);
        AssemblyStacks refund = ledger.refunds()
            .get(network);
        assertEquals(32 * 5, amount(refund, part));
        assertEquals(3 * 3 + 4 * 5, amount(refund, circuit));
        assertEquals(128 * 8, amount(refund, wafer));
        assertEquals(500, refund.fluids.get(0).amount);
        assertEquals(
            1,
            ledger.tickets()
                .size());
        assertSame(other, ledger.get(other.id));
        AssemblyLedger restored = AssemblyLedger.load(ledger.save());
        assertNull(restored.get(started.id));
        assertNull(restored.get(waiting.id));
        assertEquals(
            32 * 5,
            amount(
                restored.refunds()
                    .get(network),
                part));
    }

    @Test
    public void networkInterruptionRefundsOnlyRunningRemainderAndResumesFiveWaitingRoundsAfterReload() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket running = ticket(3);
        AssemblyLedger.Ticket waiting = ticket(5);
        ledger.add(running);
        ledger.add(waiting);
        assertTrue(running.consume(0));
        assertTrue(running.consume(1));
        ledger.interruptLine(line);
        ledger.interruptLine(line);
        AssemblyStacks refund = ledger.refunds()
            .get(network);
        assertEquals(0, amount(refund, part));
        assertEquals(9, amount(refund, circuit));
        assertEquals(384, amount(refund, wafer));
        assertTrue(refund.fluids.isEmpty());
        assertNull(ledger.get(running.id));
        assertSame(waiting, ledger.get(waiting.id));
        assertEquals(160, waiting.item(0).stackSize);
        assertEquals(500, waiting.fluid(0).amount);

        AssemblyLedger restored = AssemblyLedger.load(ledger.save());
        restored.interruptLine(line);
        AssemblyLedger.Ticket resumed = restored.get(waiting.id);
        assertNotNull(resumed);
        for (int stage = 0; stage < 7; stage++) assertTrue(resumed.consume(stage));
        restored.complete(resumed.id);
        assertTrue(
            restored.tickets()
                .isEmpty());
        assertEquals(
            9,
            amount(
                restored.refunds()
                    .get(network),
                circuit));
        assertEquals(
            384,
            amount(
                restored.refunds()
                    .get(network),
                wafer));
    }

    @Test
    public void interruptedWaitingReservationStillFollowsPatternRemovalRefundRules() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket batch = ticket(8);
        ledger.add(batch);
        AssemblyLedger.Ticket waiting = batch.split(3);
        ledger.add(waiting);
        assertTrue(batch.consume(0));
        ledger.interruptLine(line);
        assertEquals(
            1,
            ledger.tickets()
                .size());
        assertNotNull(ledger.get(waiting.id));
        assertEquals(
            0,
            amount(
                ledger.refunds()
                    .get(network),
                part));
        ledger.cancelPattern(source, pattern);
        assertTrue(
            ledger.tickets()
                .isEmpty());
        assertEquals(
            160,
            amount(
                ledger.refunds()
                    .get(network),
                part));
        assertEquals(
            500,
            ledger.refunds()
                .get(network).fluids.get(0).amount);
        assertEquals(
            32,
            amount(
                ledger.refunds()
                    .get(network),
                circuit));
    }

    @Test
    public void removedMasterReturnsStartedRemaindersAsWellAsUnstartedStockExactlyOnce() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket started = ticket(3);
        AssemblyLedger.Ticket waiting = ticket(5);
        ledger.add(started);
        ledger.add(waiting);
        assertTrue(started.consume(0));
        assertTrue(started.consume(1));
        assertTrue(started.consume(2));
        ledger.abortMaster(master);
        ledger.abortLine(line);
        ledger.abortMaster(master);
        AssemblyStacks refund = ledger.refunds()
            .get(network);
        assertEquals(160, amount(refund, part));
        assertEquals(2 * 3 + 4 * 5, amount(refund, circuit));
        assertEquals(128 * 8, amount(refund, wafer));
        assertEquals(500, refund.fluids.get(0).amount);
        assertTrue(
            ledger.tickets()
                .isEmpty());
    }

    @Test
    public void failedSharedLineReturnsEachBatchToItsOwnOriginNetwork() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket first = ticket(1);
        UUID secondNetwork = UUID.randomUUID();
        AssemblyPlan plan = AssemblyPlan.create(recipe(), stock(2), fluids(2), 2);
        AssemblyLedger.Ticket second = new AssemblyLedger.Ticket(
            UUID.randomUUID(),
            line,
            UUID.randomUUID(),
            UUID.randomUUID(),
            secondNetwork,
            81234,
            2,
            plan.stages,
            plan.fluids);
        ledger.add(first);
        ledger.add(second);
        assertTrue(first.consume(0));
        ledger.abortLine(line);
        assertEquals(
            0,
            amount(
                ledger.refunds()
                    .get(network),
                part));
        assertTrue(
            ledger.refunds()
                .get(network).fluids.isEmpty());
        assertEquals(
            64,
            amount(
                ledger.refunds()
                    .get(secondNetwork),
                part));
        assertEquals(
            200,
            ledger.refunds()
                .get(secondNetwork).fluids.get(0).amount);
        assertTrue(
            ledger.tickets()
                .isEmpty());
    }

    @Test
    public void ordinaryLineConsumesEveryIngredientAndFluidAtLaunchOnlyOnce() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket ticket = ticket(8);
        ledger.add(ticket);
        assertTrue(ledger.consumeBatch(ticket.id, 8));
        assertTrue(
            ticket.remainder()
                .empty());
        assertNull(ledger.get(ticket.id));
        assertFalse(ledger.consumeBatch(ticket.id, 8));
        ledger.abortLine(line);
        assertTrue(
            ledger.refunds()
                .isEmpty());
    }

    @Test
    public void ordinaryLineKeepsUnusedBatchCapacityUnstartedAcrossSaveAndStop() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket ticket = ticket(8);
        ledger.add(ticket);
        assertTrue(ledger.consumeBatch(ticket.id, 3));
        ledger = AssemblyLedger.load(ledger.save());
        assertEquals(
            1,
            ledger.tickets()
                .size());
        assertEquals(
            5,
            ledger.tickets()
                .get(0).parallel);
        assertFalse(
            ledger.tickets()
                .get(0)
                .started());
        ledger.interruptLine(line);
        assertEquals(
            1,
            ledger.tickets()
                .size());
        ledger.abortLine(line);
        assertEquals(
            160,
            amount(
                ledger.refunds()
                    .get(network),
                part));
        assertEquals(
            20,
            amount(
                ledger.refunds()
                    .get(network),
                circuit));
        assertEquals(
            640,
            amount(
                ledger.refunds()
                    .get(network),
                wafer));
        assertEquals(
            500,
            ledger.refunds()
                .get(network).fluids.get(0).amount);
        ledger.abortLine(line);
        assertEquals(
            160,
            amount(
                ledger.refunds()
                    .get(network),
                part));
    }

    @Test
    public void ordinaryLineRejectsInvalidParallelAndStartedPipelineTicketsWithoutConsumption() {
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket ticket = ticket(8);
        ledger.add(ticket);
        assertFalse(ledger.consumeBatch(ticket.id, 0));
        assertFalse(ledger.consumeBatch(ticket.id, 9));
        assertEquals(256, amount(ticket.remainder(), part));
        assertEquals(800, ticket.remainder().fluids.get(0).amount);
        assertTrue(ticket.consume(0));
        assertFalse(ledger.consumeBatch(ticket.id, 8));
        assertEquals(1, ticket.nextStage());
        assertEquals(32, amount(ticket.remainder(), circuit));
    }

    private static int amount(AssemblyStacks stacks, Item item) {
        return stacks.items.stream()
            .filter(stack -> stack.getItem() == item)
            .mapToInt(stack -> stack.stackSize)
            .sum();
    }
}
