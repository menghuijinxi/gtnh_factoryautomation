package dev.gtnh.factoryautomation.ae.web;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.storage.IBaseMonitor;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.IMEMonitorHandlerReceiver;
import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import dev.gtnh.portprobe.api.web.WebJson;
import dev.gtnh.portprobe.api.web.WebPresentation;
import dev.gtnh.webaccount.WebPerformance;

/** Server-thread-only network observations. No personal presentation or permissions are cached here. */
final class AeWebInventory implements IMEMonitorHandlerReceiver {

    private static final Map<IGrid, AeWebInventory> networks = new IdentityHashMap<>();
    private static final int HISTORY = 8192;
    private final Map<IAEStackType<?>, IMEMonitor<?>> monitors = new IdentityHashMap<>();
    private final Map<IAEStackType<?>, Set<IAEStack<?>>> changed = new IdentityHashMap<>();
    private final Map<String, Entry> rows = new LinkedHashMap<>();
    private final Map<String, String> byPresentation = new java.util.HashMap<>();
    private final List<String> slots = new ArrayList<>();
    private final ArrayDeque<Change> history = new ArrayDeque<>();
    private String epoch = UUID.randomUUID()
        .toString();
    private long version, accessed = System.currentTimeMillis();
    private boolean rebuild = true, closed;

    static JsonObject sync(TileWebInterface tile, UUID viewer, JsonObject input) throws Exception {
        IGrid grid = tile.getProxy()
            .getGrid();
        AeWebInventory state = networks.get(grid);
        if (state == null) {
            if (networks.size() >= 32) {
                IGrid oldest = Collections
                    .min(networks.entrySet(), java.util.Comparator.comparingLong(e -> e.getValue().accessed))
                    .getKey();
                networks.remove(oldest)
                    .close();
            }
            state = new AeWebInventory();
            networks.put(grid, state);
        }
        state.accessed = System.currentTimeMillis();
        state.connect(tile);
        long start = System.nanoTime();
        state.refresh(viewer);
        WebPerformance.record("inventory.refresh", System.nanoTime() - start);
        return state.page(viewer, input);
    }

    static void expire() {
        long now = System.currentTimeMillis();
        networks.values()
            .removeIf(state -> {
                if (now - state.accessed < 120000) return false;
                state.close();
                return true;
            });
    }

    static void clear() {
        networks.values()
            .forEach(AeWebInventory::close);
        networks.clear();
    }

    private void close() {
        closed = true;
        monitors.values()
            .forEach(monitor -> monitor.removeListener(this));
    }

    private void connect(TileWebInterface tile) throws Exception {
        for (IAEStackType<?> type : AEStackTypeRegistry.getAllTypes()) {
            IMEMonitor<?> monitor = tile.getProxy()
                .getStorage()
                .getMEMonitor(type);
            if (monitors.get(type) == monitor) continue;
            IMEMonitor<?> old = monitors.remove(type);
            if (old != null) old.removeListener(this);
            if (monitor != null) {
                monitors.put(type, monitor);
                monitor.addListener(this, this);
            }
            rebuild = true;
        }
    }

    private void refresh(UUID viewer) {
        // The shared snapshot must contain defaults only. Personal overlays are added to authorized replies.
        WebPresentation.leave();
        try {
            if (rebuild) {
                rows.clear();
                byPresentation.clear();
                slots.clear();
                history.clear();
                version = 0;
                epoch = UUID.randomUUID()
                    .toString();
                for (IMEMonitor<?> monitor : monitors.values())
                    for (IAEStack<?> stack : monitor.getStorageList()) put(stack);
                history.clear();
                changed.clear();
                rebuild = false;
                WebPerformance.add("inventory.rebuild", 1);
                return;
            }
            for (Map.Entry<IAEStackType<?>, Set<IAEStack<?>>> group : changed.entrySet()) {
                IMEMonitor<?> monitor = monitors.get(group.getKey());
                if (monitor == null) continue;
                IItemList current = monitor.getStorageList();
                for (Object value : group.getValue()) {
                    IAEStack<?> update = (IAEStack<?>) value;
                    IAEStack<?> actual = (IAEStack<?>) current.findPrecise(update);
                    if (actual != null) put(actual);
                    else {
                        IAEStack<?> removed = update.copy();
                        removed.reset();
                        put(removed);
                    }
                }
            }
            changed.clear();
            // Compact tombstones using a new epoch; clients recover through the normal reset path.
            if (slots.size() > rows.size() * 2 + 8192) rebuild = true;
        } finally {
            WebPresentation.enter(viewer);
        }
    }

    private void put(IAEStack<?> stack) {
        JsonObject descriptor = AeWebServer.describe(stack, stack.getStackSize());
        String key = descriptor.get("key")
            .getAsString();
        Entry previous = rows.get(key);
        if (stack.getStackSize() == 0 && !stack.isCraftable()) {
            if (previous != null) byPresentation.remove(WebJson.text(previous.defaults, "presentationKey", key));
            if (rows.remove(key) != null) append(new Change(++version, key, null));
            return;
        }
        if (previous != null && previous.count == stack.getStackSize() && previous.craftable == stack.isCraftable())
            return;
        if (previous == null) slots.add(key);
        Entry next = new Entry(key, descriptor, stack.getStackSize(), stack.isCraftable());
        rows.put(key, next);
        byPresentation.put(WebJson.text(descriptor, "presentationKey", key), key);
        append(new Change(++version, key, next));
    }

    private void append(Change change) {
        history.add(change);
        while (history.size() > HISTORY) history.remove();
        WebPerformance.add("inventory.changes", 1);
    }

    private JsonObject page(UUID viewer, JsonObject input) {
        String requestedEpoch = WebJson.text(input, "epoch", "");
        long since;
        try {
            since = Long.parseLong(WebJson.text(input, "version", "0"));
        } catch (NumberFormatException invalid) {
            since = -1;
        }
        long presentationSince;
        try {
            presentationSince = Long.parseLong(WebJson.text(input, "presentationVersion", "0"));
        } catch (NumberFormatException invalid) {
            presentationSince = -1;
        }
        long through = Math.max(since, Math.min(version, number(input, "through", version)));
        long presentationThrough = number(input, "presentationThrough", WebPresentation.updates("", 0).version);
        WebPresentation.Updates updates = WebPresentation
            .updates(WebJson.text(input, "presentationEpoch", ""), presentationSince, presentationThrough);
        boolean reset = updates.reset || !epoch.equals(requestedEpoch)
            || since < 0
            || since > version
            || !history.isEmpty() && since < history.peek().version - 1;
        boolean full = reset || input.has("cursor");
        int cursor = reset ? 0 : WebJson.integer(input, "cursor", 0, 0, slots.size());
        int until = reset ? slots.size() : WebJson.integer(input, "until", slots.size(), cursor, slots.size());
        JsonArray items = new JsonArray(), removed = new JsonArray();
        long nextVersion = reset ? version : since;
        boolean batch = "1".equals(WebJson.text(input, "batch", ""));
        if (full) {
            int bytes = 0, inspected = 0;
            while (cursor < until && items.size() < (batch ? 1024 : 256)
                && bytes < (batch ? 1048576 : 262144)
                && inspected++ < (batch ? 2048 : 512)) {
                String key = slots.get(cursor++);
                Entry entry = rows.get(key);
                if (entry == null) continue;
                JsonObject row = entry.display();
                items.add(row);
                bytes += row.toString()
                    .length() * 3;
            }
        } else {
            Map<String, Change> latest = new LinkedHashMap<>();
            int inspected = 0;
            if (since < version) for (Change change : history) {
                if (change.version <= since) continue;
                if (change.version > through) break;
                latest.put(change.key, change);
                nextVersion = change.version;
                if (++inspected >= (batch ? 512 : 128)) break;
            }
            for (Change change : latest.values()) {
                if (change.entry == null) removed.add(new com.google.gson.JsonPrimitive(change.key));
                else items.add(change.entry.display());
            }
        }
        JsonArray visible = new JsonArray();
        if (!full) for (String presentation : updates.keys) {
            Entry entry = rows.get(byPresentation.get(presentation));
            if (entry != null) visible.add(entry.display());
        }
        for (int n = 0; n < 24; n++) {
            String keys = WebJson.text(input, "seen" + n, "");
            for (String key : keys.split(",")) {
                Entry entry = rows.get(key);
                if (entry != null) visible.add(entry.display());
            }
        }
        JsonObject result = new JsonObject();
        result.addProperty("inventorySync", 1);
        result.addProperty("presentationEpoch", updates.epoch);
        result.addProperty(
            "presentationVersion",
            Long.toString(full && !reset && input.has("presentationVersion") ? presentationSince : updates.version));
        result.addProperty("epoch", epoch);
        result.addProperty("version", Long.toString(nextVersion));
        // Freeze a round's target. Changes arriving between pages belong to the next refresh.
        result.addProperty("through", Long.toString(through));
        result.addProperty("presentationThrough", Long.toString(presentationThrough));
        result.addProperty("reset", reset);
        result.addProperty("full", full);
        result.addProperty("until", until);
        result.addProperty("more", full ? cursor < until : nextVersion < through || updates.more);
        if (full && cursor < until) result.addProperty("cursor", cursor);
        result.addProperty("types", rows.size());
        result.add("items", items);
        result.add("removed", removed);
        result.add("presentations", visible);
        WebPerformance.add("inventory.rowsSent", items.size());
        return result;
    }

    private static long number(JsonObject input, String key, long fallback) {
        try {
            return Long.parseLong(WebJson.text(input, key, Long.toString(fallback)));
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    @Override
    public boolean isValid(Object token) {
        return !closed && token == this;
    }

    @Override
    public void postChange(IBaseMonitor monitor, Iterable change, BaseActionSource source) {
        for (Object value : change) {
            IAEStack<?> stack = (IAEStack<?>) value;
            Set<IAEStack<?>> pending = changed.computeIfAbsent(stack.getStackType(), type -> new HashSet<>());
            // Keep identities even when deltas cancel to zero; resolve the latest absolute state at flush.
            pending.add(stack.copy());
            if (pending.size() > 100000) {
                rebuild = true;
                changed.clear();
                break;
            }
        }
    }

    @Override
    public void onListUpdate() {
        rebuild = true;
    }

    private static final class Entry {

        final String key;
        final JsonObject defaults;
        final long count;
        final boolean craftable;

        Entry(String key, JsonObject defaults, long count, boolean craftable) {
            this.key = key;
            this.defaults = defaults;
            this.count = count;
            this.craftable = craftable;
        }

        JsonObject display() {
            JsonObject row = new JsonObject();
            for (Map.Entry<String, com.google.gson.JsonElement> field : defaults.entrySet())
                row.add(field.getKey(), field.getValue());
            row = WebPresentation.decorate(WebJson.text(row, "presentationKey", key), row);
            row.addProperty("count", Long.toString(count));
            row.addProperty("craftable", craftable);
            return row;
        }
    }

    private static final class Change {

        final long version;
        final String key;
        final Entry entry;

        Change(long version, String key, Entry entry) {
            this.version = version;
            this.key = key;
            this.entry = entry;
        }
    }
}
