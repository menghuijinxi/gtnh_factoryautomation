package dev.gtnh.factoryautomation.ae.diagnostic;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import appeng.api.config.Actionable;
import appeng.api.storage.data.IAEStack;

/** Short lived, on-demand counters. Never infer transfers from inventory deltas or simulate an operation. */
public final class TransferObservations {

    static final int MAX_COUNTERS = 2048;
    static final int MAX_PER_OWNER = 16;
    static final long TIMEOUT = TimeUnit.SECONDS.toNanos(45);
    private static final Map<Object, List<Counter>> counters = new IdentityHashMap<>();
    private static int size;

    public static final class Counter {

        public BigInteger amount = BigInteger.ZERO;
        public final long started = System.currentTimeMillis();
        public long lastTransfer;
        private final IAEStack<?> resource;
        private final String context;
        private final boolean extraction;
        private long expires;

        private Counter(IAEStack<?> resource, String context, boolean extraction) {
            this.resource = resource.copy();
            this.resource.setStackSize(1);
            this.context = context;
            this.extraction = extraction;
        }
    }

    public static Counter watch(Object owner, IAEStack<?> resource, String context, boolean extraction) {
        return watch(owner, resource, context, extraction, System.nanoTime());
    }

    public static boolean watching(Object owner) {
        List<Counter> list = counters.get(owner);
        if (list == null) return false;
        long now = System.nanoTime();
        for (Counter counter : list) if (counter.expires - now > 0) return true;
        return false;
    }

    static Counter watch(Object owner, IAEStack<?> resource, String context, boolean extraction, long now) {
        expire(now);
        List<Counter> list = counters.computeIfAbsent(owner, ignored -> new ArrayList<>());
        for (Counter counter : list) {
            if (counter.extraction == extraction && counter.context.equals(context)
                && same(counter.resource, resource)) {
                counter.expires = now + TIMEOUT;
                return counter;
            }
        }
        int previous = list.size();
        list.removeIf(counter -> counter.extraction == extraction && same(counter.resource, resource));
        size -= previous - list.size();
        if (size >= MAX_COUNTERS || list.size() >= MAX_PER_OWNER) return null;
        Counter counter = new Counter(resource, context, extraction);
        counter.expires = now + TIMEOUT;
        list.add(counter);
        size++;
        return counter;
    }

    /** The original operation always executes exactly once, even when no one is watching. */
    public static <T extends IAEStack<?>> T insertion(Object owner, T input, Actionable mode, Supplier<T> operation) {
        long requested = input == null ? 0 : input.getStackSize();
        T remainder = operation.get();
        record(owner, input, false, mode, requested - (remainder == null ? 0 : remainder.getStackSize()));
        return remainder;
    }

    public static <T extends IAEStack<?>> T extraction(Object owner, T input, Actionable mode, Supplier<T> operation) {
        T extracted = operation.get();
        record(
            owner,
            extracted == null ? input : extracted,
            true,
            mode,
            extracted == null ? 0 : extracted.getStackSize());
        return extracted;
    }

    private static void record(Object owner, IAEStack<?> resource, boolean extraction, Actionable mode, long amount) {
        if (mode != Actionable.MODULATE || amount <= 0 || resource == null) return;
        List<Counter> list = counters.get(owner);
        if (list == null) return;
        long now = System.nanoTime();
        // Third-party resource implementations must not make a successful transport fail.
        try {
            for (Counter counter : list)
                if (counter.expires - now > 0 && counter.extraction == extraction && same(counter.resource, resource)) {
                    counter.amount = counter.amount.add(BigInteger.valueOf(amount));
                    counter.lastTransfer = System.currentTimeMillis();
                }
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private static boolean same(IAEStack<?> first, IAEStack<?> second) {
        return first.getStackType()
            .getId()
            .equals(
                second.getStackType()
                    .getId())
            && first.isSameType((Object) second);
    }

    private static void expire(long now) {
        Iterator<List<Counter>> owners = counters.values()
            .iterator();
        while (owners.hasNext()) {
            List<Counter> list = owners.next();
            int before = list.size();
            list.removeIf(counter -> counter.expires - now <= 0);
            size -= before - list.size();
            if (list.isEmpty()) owners.remove();
        }
    }

    public static void clear() {
        counters.clear();
        size = 0;
    }

    private TransferObservations() {}
}
