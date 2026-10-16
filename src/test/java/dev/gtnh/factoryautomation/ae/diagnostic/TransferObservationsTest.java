package dev.gtnh.factoryautomation.ae.diagnostic;

import static org.junit.Assert.*;

import java.math.BigInteger;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.config.Actionable;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class TransferObservationsTest {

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
    public void countsOnlyAcceptedAmountsAndExecutesTheOriginalOperationOnce() {
        Object owner = new Object();
        assertFalse(TransferObservations.watching(owner));
        AEItemStack input = AEItemStack.create(ToolBagTestItems.ordinary(64));
        TransferObservations.Counter counter = TransferObservations.watch(owner, input, "a->b", false);
        assertTrue(TransferObservations.watching(owner));
        AtomicInteger calls = new AtomicInteger();
        appeng.api.storage.data.IAEItemStack remainder = input.copy()
            .setStackSize(24);
        assertSame(remainder, TransferObservations.insertion(owner, input, Actionable.MODULATE, () -> {
            calls.incrementAndGet();
            return remainder;
        }));
        assertEquals(1, calls.get());
        assertEquals(BigInteger.valueOf(40), counter.amount);
        assertEquals(64, input.getStackSize());
        assertTrue(counter.lastTransfer >= counter.started);
        TransferObservations.insertion(owner, input, Actionable.SIMULATE, () -> null);
        TransferObservations.insertion(owner, input, Actionable.MODULATE, () -> input);
        assertEquals(BigInteger.valueOf(40), counter.amount);
        TransferObservations.clear();
        assertFalse(TransferObservations.watching(owner));
    }

    @Test
    public void extractionCountsReturnedStackAndKeepsTheTwoDirectionsIndependent() {
        Object owner = new Object();
        AEItemStack input = AEItemStack.create(ToolBagTestItems.ordinary(64));
        TransferObservations.Counter read = TransferObservations.watch(owner, input, "b->a", true);
        TransferObservations.Counter write = TransferObservations.watch(owner, input, "a->b", false);
        TransferObservations.extraction(
            owner,
            input,
            Actionable.MODULATE,
            () -> input.copy()
                .setStackSize(7));
        TransferObservations.extraction(owner, input, Actionable.SIMULATE, () -> input);
        TransferObservations.extraction(owner, input, Actionable.MODULATE, () -> null);
        assertEquals(BigInteger.valueOf(7), read.amount);
        assertEquals(BigInteger.ZERO, write.amount);
    }

    @Test
    public void distinguishesMetadataNbtFluidsAndUnwatchedOwners() {
        Object owner = new Object();
        ItemStack identity = ToolBagTestItems.ordinary(64);
        identity.setTagCompound(new NBTTagCompound());
        identity.getTagCompound()
            .setString("variant", "one");
        AEItemStack selected = AEItemStack.create(identity);
        TransferObservations.Counter counter = TransferObservations.watch(owner, selected, "route", false);
        identity.getTagCompound()
            .setString("variant", "two");
        AEItemStack other = AEItemStack.create(identity);
        TransferObservations.insertion(owner, other, Actionable.MODULATE, () -> null);
        TransferObservations.insertion(new Object(), selected, Actionable.MODULATE, () -> null);
        Fluid fluid = new Fluid("factoryautomation_transfer_test");
        FluidRegistry.registerFluid(fluid);
        AEFluidStack water = AEFluidStack.create(new FluidStack(fluid, 1000));
        TransferObservations.Counter fluids = TransferObservations.watch(owner, water, "fluid-route", false);
        TransferObservations.insertion(
            owner,
            water,
            Actionable.MODULATE,
            () -> water.copy()
                .setStackSize(250));
        assertEquals(BigInteger.ZERO, counter.amount);
        assertEquals(BigInteger.valueOf(750), fluids.amount);
        assertEquals(1000, water.getStackSize());
    }

    @Test
    public void countersSurviveRefreshButResetWhenTheDestinationOrNetworkChanges() {
        Object owner = new Object();
        AEItemStack stack = AEItemStack.create(ToolBagTestItems.ordinary(64));
        TransferObservations.Counter old = TransferObservations.watch(owner, stack, "old-grid", false);
        TransferObservations.insertion(owner, stack, Actionable.MODULATE, () -> null);
        assertSame(old, TransferObservations.watch(owner, stack, "old-grid", false));
        TransferObservations.Counter fresh = TransferObservations.watch(owner, stack, "new-grid", false);
        TransferObservations.insertion(owner, stack, Actionable.MODULATE, () -> null);
        assertEquals(BigInteger.valueOf(64), old.amount);
        assertEquals(BigInteger.valueOf(64), fresh.amount);
    }

    @Test
    public void idleCountersExpireAndAmountsDoNotOverflowALong() {
        Object owner = new Object();
        AEItemStack stack = AEItemStack.create(ToolBagTestItems.ordinary(1));
        stack.setStackSize(Long.MAX_VALUE);
        long now = System.nanoTime();
        TransferObservations.Counter first = TransferObservations.watch(owner, stack, "route", false, now);
        TransferObservations.insertion(owner, stack, Actionable.MODULATE, () -> null);
        TransferObservations.insertion(owner, stack, Actionable.MODULATE, () -> null);
        assertEquals(
            BigInteger.valueOf(Long.MAX_VALUE)
                .multiply(BigInteger.valueOf(2)),
            first.amount);
        TransferObservations.Counter next = TransferObservations
            .watch(owner, stack, "route", false, now + TransferObservations.TIMEOUT);
        assertNotSame(first, next);
        assertEquals(BigInteger.ZERO, next.amount);
    }

    @Test
    public void failedNativeOperationsPropagateWithoutRecordingAndCapacityIsBounded() {
        AEItemStack stack = AEItemStack.create(ToolBagTestItems.ordinary(1));
        Object owner = new Object();
        TransferObservations.Counter first = TransferObservations.watch(owner, stack, "route", false);
        IllegalStateException failure = new IllegalStateException("native failure");
        try {
            TransferObservations.insertion(owner, stack, Actionable.MODULATE, () -> { throw failure; });
            fail("Native failure must propagate");
        } catch (IllegalStateException expected) {
            assertSame(failure, expected);
        }
        assertEquals(BigInteger.ZERO, first.amount);
        for (int i = 1; i < TransferObservations.MAX_COUNTERS; i++)
            assertNotNull(TransferObservations.watch(new Object(), stack, "route", false));
        assertNull(TransferObservations.watch(new Object(), stack, "over-limit", false));
        assertSame(first, TransferObservations.watch(owner, stack, "route", false));
    }
}
