package dev.gtnh.factoryautomation.ae.wireless;

import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergyGridProvider;

/** A one-way, demand-driven energy provider. AE owns storage, extraction ordering and cycle detection. */
public final class WirelessEnergyTransfer implements IEnergyGridProvider {

    private static final int WINDOW = 20;
    private final Supplier<IEnergyGrid> source;
    private final LongSupplier clock;
    private final long[] ticks = new long[WINDOW];
    private final double[] amounts = new double[WINDOW];

    public WirelessEnergyTransfer(Supplier<IEnergyGrid> source, LongSupplier clock) {
        this.source = source;
        this.clock = clock;
    }

    @Override
    public double extractAEPower(double amount, Actionable mode, Set<IEnergyGrid> seen) {
        if (!(amount > 0) || !Double.isFinite(amount)) return 0;
        IEnergyGrid grid = source.get();
        if (grid == null || seen.contains(grid)) return 0;
        // Preserve the caller's traversal set and raw AE amount. A new set or CONFIG overload breaks accounting.
        double extracted = grid.extractAEPower(amount, mode, seen);
        if (mode == Actionable.MODULATE && extracted > 0) {
            long now = clock.getAsLong();
            int slot = (int) Math.floorMod(now, (long) WINDOW);
            if (ticks[slot] != now) {
                ticks[slot] = now;
                amounts[slot] = 0;
            }
            amounts[slot] += extracted;
        }
        return extracted;
    }

    @Override
    public double injectAEPower(double amount, Actionable mode, Set<IEnergyGrid> seen) {
        return amount;
    }

    @Override
    public double getEnergyDemand(double amount, Set<IEnergyGrid> seen) {
        return 0;
    }

    @Override
    public boolean calculateInfiniteStore(boolean currentInfinite, Set<IEnergyGrid> seen) {
        // A creative source must still be queried on every draw; it must never make the child permanently infinite.
        return currentInfinite;
    }

    public double transferRate() {
        long now = clock.getAsLong();
        double total = 0;
        for (int i = 0; i < WINDOW; i++) {
            if (ticks[i] <= now && ticks[i] > now - WINDOW) total += amounts[i];
        }
        return total / WINDOW;
    }

    public void resetMeter() {
        java.util.Arrays.fill(amounts, 0);
    }
}
