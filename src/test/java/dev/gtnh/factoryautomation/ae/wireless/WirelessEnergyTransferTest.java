package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

import com.google.common.collect.Multiset;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.energy.IAEPowerStorage;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergyGridProvider;
import appeng.me.cache.EnergyGridCache;

/** Uses AE's actual traversal, local-first extraction and infinite-store calculation, without a game world. */
public class WirelessEnergyTransferTest {

    @Test
    public void childUsesLocalCellsFirstAndDrawsOnlyTheDeficitWithoutFillingItsCells() throws Exception {
        EnergyGridCache parent = new EnergyGridCache(null), child = new EnergyGridCache(null);
        Cell source = cell(parent, 100), local = cell(child, 6);
        WirelessEnergyTransfer transfer = link(child, parent, new AtomicLong(30));
        assertEquals(10, draw(child, 10, Actionable.SIMULATE), 0);
        assertEquals(6, local.stored, 0);
        assertEquals(100, source.stored, 0);
        assertEquals(0, transfer.transferRate(), 0);
        assertEquals(10, draw(child, 10, Actionable.MODULATE), 0);
        assertEquals(0, local.stored, 0);
        assertEquals(96, source.stored, 0);
        assertEquals(0.2, transfer.transferRate(), 0);
        assertEquals(0, local.injections);
        assertEquals(0, source.injections);
    }

    @Test
    public void exhaustedSourcesReturnOnlyAvailablePowerAndSimulationDoesNotSpendOrCountIt() throws Exception {
        EnergyGridCache parent = new EnergyGridCache(null), child = new EnergyGridCache(null);
        Cell source = cell(parent, 5);
        AtomicLong time = new AtomicLong(50);
        WirelessEnergyTransfer transfer = link(child, parent, time);
        for (int i = 0; i < 4; i++) assertEquals(5, draw(child, 20, Actionable.SIMULATE), 0);
        assertEquals(0, transfer.transferRate(), 0);
        assertEquals(5, draw(child, 20, Actionable.MODULATE), 0);
        assertEquals(0, source.stored, 0);
        assertEquals(0, draw(child, 20, Actionable.MODULATE), 0);
        assertEquals(0.25, transfer.transferRate(), 0);
        time.set(69);
        assertEquals(0.25, transfer.transferRate(), 0);
        time.set(70);
        assertEquals(0, transfer.transferRate(), 0);
    }

    @Test
    public void cyclicBindingsTerminateAndSharedSourceCannotBeCountedTwice() throws Exception {
        EnergyGridCache a = new EnergyGridCache(null), b = new EnergyGridCache(null);
        link(a, b, new AtomicLong());
        link(b, a, new AtomicLong());
        assertEquals(0, draw(a, 100, Actionable.SIMULATE), 0);
        assertEquals(0, draw(a, 100, Actionable.MODULATE), 0);
        Cell stock = cell(b, 7);
        link(a, b, new AtomicLong());
        assertEquals(7, draw(a, 100, Actionable.SIMULATE), 0);
        assertEquals(7, draw(a, 100, Actionable.MODULATE), 0);
        assertEquals(0, stock.stored, 0);
        assertEquals(0, draw(a, 100, Actionable.MODULATE), 0);
    }

    @Test
    public void differentChildrenCompeteForRealSourceStockWithoutAnArtificialTransferLimit() throws Exception {
        EnergyGridCache parent = new EnergyGridCache(null), a = new EnergyGridCache(null),
            b = new EnergyGridCache(null);
        Cell stock = cell(parent, 100_000);
        link(a, parent, new AtomicLong());
        link(b, parent, new AtomicLong());
        assertEquals(80_000, draw(a, 80_000, Actionable.MODULATE), 0);
        assertEquals(20_000, draw(b, 80_000, Actionable.MODULATE), 0);
        assertEquals(0, stock.stored, 0);
    }

    @Test
    public void configuredPowerMultiplierIsAppliedOnceAcrossTheWirelessLink() throws Exception {
        EnergyGridCache parent = new EnergyGridCache(null), child = new EnergyGridCache(null);
        Cell source = cell(parent, 100);
        WirelessEnergyTransfer transfer = link(child, parent, new AtomicLong());
        double previous = PowerMultiplier.CONFIG.multiplier;
        try {
            PowerMultiplier.CONFIG.multiplier = 3;
            assertEquals(10, child.extractAEPower(10, Actionable.MODULATE, PowerMultiplier.CONFIG), 0);
            assertEquals(70, source.stored, 0);
            assertEquals(1.5, transfer.transferRate(), 0);
        } finally {
            PowerMultiplier.CONFIG.multiplier = previous;
        }
    }

    @Test
    public void creativeParentDoesNotTurnChildInfiniteAndDisconnectionStopsAllSubsequentDraws() throws Exception {
        EnergyGridCache parent = new EnergyGridCache(null), child = new EnergyGridCache(null);
        parent.setHasInfiniteStore(true);
        AtomicReference<IEnergyGrid> source = new AtomicReference<>(parent);
        AtomicLong time = new AtomicLong(10);
        WirelessEnergyTransfer transfer = new WirelessEnergyTransfer(source::get, time::get);
        providers(child).add(transfer);
        assertEquals(1_000_000, draw(child, 1_000_000, Actionable.MODULATE), 0);
        Set<IEnergyGrid> seen = new HashSet<>();
        assertFalse(child.calculateInfiniteStore(false, seen));
        assertFalse(child.getHasInfiniteStore());
        assertFalse(seen.contains(parent));
        assertTrue(parent.getHasInfiniteStore());
        source.set(null);
        assertEquals(0, draw(child, 1, Actionable.SIMULATE), 0);
        assertEquals(0, draw(child, 1, Actionable.MODULATE), 0);
        transfer.resetMeter();
        assertEquals(0, transfer.transferRate(), 0);
    }

    @Test
    public void energyInjectionAndDemandNeverSendChildPowerBackToTheParent() throws Exception {
        EnergyGridCache parent = new EnergyGridCache(null);
        Cell source = cell(parent, 100);
        WirelessEnergyTransfer transfer = new WirelessEnergyTransfer(() -> parent, () -> 0);
        for (Actionable mode : Actionable.values())
            assertEquals(15, transfer.injectAEPower(15, mode, new HashSet<>()), 0);
        assertEquals(0, transfer.getEnergyDemand(1000, new HashSet<>()), 0);
        assertEquals(100, source.stored, 0);
        assertEquals(0, source.injections);
        assertTrue(transfer.calculateInfiniteStore(true, new HashSet<>()));
    }

    private static double draw(IEnergyGrid grid, double amount, Actionable mode) {
        return grid.extractAEPower(amount, mode, PowerMultiplier.ONE);
    }

    private static WirelessEnergyTransfer link(EnergyGridCache child, IEnergyGrid parent, AtomicLong clock)
        throws Exception {
        WirelessEnergyTransfer transfer = new WirelessEnergyTransfer(() -> parent, clock::get);
        providers(child).add(transfer);
        return transfer;
    }

    @SuppressWarnings("unchecked")
    private static Multiset<IEnergyGridProvider> providers(EnergyGridCache grid) throws Exception {
        Field field = EnergyGridCache.class.getDeclaredField("energyGridProviders");
        field.setAccessible(true);
        return (Multiset<IEnergyGridProvider>) field.get(grid);
    }

    @SuppressWarnings("unchecked")
    private static Cell cell(EnergyGridCache grid, double stored) throws Exception {
        Cell cell = new Cell(stored);
        Field field = EnergyGridCache.class.getDeclaredField("providers");
        field.setAccessible(true);
        ((Set<IAEPowerStorage>) field.get(grid)).add(cell.proxy);
        return cell;
    }

    private static final class Cell {

        private double stored;
        private int injections;
        private final IAEPowerStorage proxy = (IAEPowerStorage) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IAEPowerStorage.class },
            (proxy, method, args) -> {
                return switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "getAECurrentPower" -> stored;
                    case "isInfinite" -> false;
                    case "extractAEPower" -> {
                        double result = Math.min(stored, (double) args[0]);
                        if (args[1] == Actionable.MODULATE) stored -= result;
                        yield result;
                    }
                    case "injectAEPower" -> {
                        injections++;
                        yield args[0];
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                };
            });

        private Cell(double stored) {
            this.stored = stored;
        }
    }
}
