package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongUnaryOperator;
import java.util.function.Predicate;

import net.minecraft.item.ItemStack;

import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.util.ItemStackPredicate;
import com.gtnewhorizon.structurelib.util.ItemStackPredicate.NBTMode;

/** Keeps simulated withdrawals from a shared remote inventory consistent within one material query. */
public final class MaterialSimulation {

    private static final ThreadLocal<MaterialSimulation> ACTIVE = new ThreadLocal<>();
    private final Map<Object, List<Reservation>> inventories = new IdentityHashMap<>();

    private MaterialSimulation() {}

    public static boolean isActive() {
        return ACTIVE.get() != null;
    }

    /** Filtered views expose their underlying inventory, so several terminal views share one reservation. */
    public interface InventoryIdentity {

        Object materialInventoryIdentity();
    }

    public static Map<ItemStack, Integer> query(IItemSource source, Predicate<ItemStack> predicate, int count) {
        MaterialSimulation previous = ACTIVE.get();
        ACTIVE.set(new MaterialSimulation());
        try {
            return source.take(predicate, true, count);
        } finally {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
    }

    /** The callback only queries storage; previously reserved items are removed from its simulated result. */
    public static long extract(Object inventory, ItemStack item, long requested, LongUnaryOperator simulate) {
        MaterialSimulation active = ACTIVE.get();
        if (active == null) return simulate.applyAsLong(requested);
        Object identity = inventory instanceof InventoryIdentity
            ? ((InventoryIdentity) inventory).materialInventoryIdentity()
            : inventory;
        List<Reservation> reservations = active.inventories.computeIfAbsent(identity, ignored -> new ArrayList<>());
        Reservation reservation = null;
        for (Reservation candidate : reservations) {
            if (candidate.matches.test(item)) {
                reservation = candidate;
                break;
            }
        }
        if (reservation == null) {
            reservation = new Reservation(item);
            reservations.add(reservation);
        }
        long totalRequest = requested > Long.MAX_VALUE - reservation.count ? Long.MAX_VALUE
            : requested + reservation.count;
        long available = simulate.applyAsLong(totalRequest);
        long extracted = Math.min(requested, Math.max(0, available - reservation.count));
        reservation.count += extracted;
        return extracted;
    }

    private static final class Reservation {

        final Predicate<ItemStack> matches;
        long count;

        Reservation(ItemStack item) {
            matches = ItemStackPredicate.from(item.copy(), NBTMode.EXACT);
        }
    }
}
