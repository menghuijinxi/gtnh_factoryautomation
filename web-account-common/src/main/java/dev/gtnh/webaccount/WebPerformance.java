package dev.gtnh.webaccount;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded aggregate counters only; never contains identities, NBT, URLs or account information. */
public final class WebPerformance {

    private static final Map<String, long[]> values = new LinkedHashMap<>();

    private WebPerformance() {}

    public static synchronized void add(String name, long value) {
        if (!values.containsKey(name) && values.size() >= 48) return;
        values.computeIfAbsent(name, ignored -> new long[3])[0] += value;
    }

    public static synchronized void record(String name, long nanos) {
        if (!values.containsKey(name) && values.size() >= 48) return;
        long[] value = values.computeIfAbsent(name, ignored -> new long[3]);
        value[0]++;
        value[1] += nanos;
        value[2] = Math.max(value[2], nanos);
    }

    public static synchronized String summary() {
        StringBuilder result = new StringBuilder();
        values.forEach(
            (name, value) -> result.append(name)
                .append('=')
                .append(value[0])
                .append('/')
                .append(value[1] / 1000000)
                .append("ms/")
                .append(value[2] / 1000000)
                .append("ms "));
        values.clear();
        return result.toString()
            .trim();
    }
}
