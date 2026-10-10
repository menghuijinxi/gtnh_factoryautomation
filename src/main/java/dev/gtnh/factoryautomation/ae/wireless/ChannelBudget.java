package dev.gtnh.factoryautomation.ae.wireless;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reservations against a completed AE routing snapshot, shared by every new connection in one scheduling pass. */
public final class ChannelBudget {

    private final Map<Object, Integer> reserved = new HashMap<>();

    public int available(List<Limit> path) {
        int available = Integer.MAX_VALUE;
        for (Limit limit : path) available = Math.min(available, limit.available - reserved.getOrDefault(limit.key, 0));
        return Math.max(0, available);
    }

    public boolean reserve(List<Limit> path) {
        return reserve(path, 1);
    }

    public boolean reserve(List<Limit> path, int amount) {
        if (amount <= 0 || available(path) < amount) return false;
        Set<Object> visited = new HashSet<>();
        for (Limit limit : path) {
            if (visited.add(limit.key)) reserved.merge(limit.key, amount, Integer::sum);
        }
        return true;
    }

    public static final class Limit {

        private final Object key;
        private final int available;

        public Limit(Object key, int available) {
            this.key = key;
            this.available = available;
        }
    }
}
