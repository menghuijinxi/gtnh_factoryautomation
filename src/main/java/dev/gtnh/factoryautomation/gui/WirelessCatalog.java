package dev.gtnh.factoryautomation.gui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiPredicate;

import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.network.WirelessSnapshot;

/** Publish complete authorized catalogs atomically; keep the previous list visible during refresh. */
final class WirelessCatalog {

    private final BiPredicate<String, String> matcher;
    private final Map<String, WirelessSnapshot.Row> pending = new LinkedHashMap<>();
    private List<WirelessSnapshot.Row> rows = new ArrayList<>();
    private boolean ready;
    private boolean loading;
    private int page;

    WirelessCatalog(BiPredicate<String, String> matcher) {
        this.matcher = matcher;
    }

    void begin() {
        pending.clear();
        page = 0;
        loading = true;
    }

    void clear() {
        rows.clear();
        ready = false;
        begin();
    }

    boolean accept(WirelessSnapshot snapshot) {
        if (!loading || !snapshot.catalog || snapshot.page != page) return false;
        for (WirelessSnapshot.Row row : snapshot.rows) pending.put(row.network, row);
        if ((long) (page + 1) * WirelessSnapshot.CATALOG_PAGE_SIZE < snapshot.total) {
            page++;
        } else {
            rows = new ArrayList<>(pending.values());
            rows.sort(Comparator.comparingInt(row -> row.number));
            pending.clear();
            loading = false;
            ready = true;
        }
        return true;
    }

    List<WirelessSnapshot.Row> search(String query) {
        String normalized = NetworkDirectory.cleanName(query)
            .toLowerCase(Locale.ROOT);
        List<WirelessSnapshot.Row> result = new ArrayList<>();
        for (WirelessSnapshot.Row row : rows) {
            if (normalized.isEmpty() || Integer.toString(row.number)
                .contains(normalized) || matcher.test(row.name, normalized)) result.add(row);
        }
        return result;
    }

    int page() {
        return page;
    }

    boolean loading() {
        return loading;
    }

    boolean ready() {
        return ready;
    }
}
