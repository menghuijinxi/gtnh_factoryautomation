package dev.gtnh.factoryautomation.ae.web;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.Future;

import com.glodblock.github.common.tile.TileLevelMaintainer;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.storage.data.IAEStack;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebJson;
import dev.gtnh.portprobe.api.web.WebSearch;
import dev.gtnh.webaccount.PresentationData;

/** The pinned AE2FC requester owns scheduling, persistence and crafting links. */
final class AeWebRequesters {

    private static final Map<TileLevelMaintainer, String> ids = new WeakHashMap<>();

    static void clear() {
        ids.clear();
    }

    static Map<String, TileLevelMaintainer> providers(IGrid grid) {
        Map<String, TileLevelMaintainer> found = new LinkedHashMap<>();
        int scanned = 0;
        for (Class<? extends IGridHost> type : grid.getMachinesClasses()) {
            if (!TileLevelMaintainer.class.isAssignableFrom(type)) continue;
            for (IGridNode node : grid.getMachines(type)) {
                if (++scanned > 4096) throw new WebFailure(409, "requester_scan_limit");
                if (!(node.getMachine() instanceof TileLevelMaintainer)) continue;
                TileLevelMaintainer requester = (TileLevelMaintainer) node.getMachine();
                if (requester.isInvalid() || requester.getWorldObj() == null
                    || requester.getWorldObj()
                        .getTileEntity(requester.xCoord, requester.yCoord, requester.zCoord) != requester
                    || node.getGrid() != grid) continue;
                found.put(
                    ids.computeIfAbsent(
                        requester,
                        value -> UUID.randomUUID()
                            .toString()),
                    requester);
            }
        }
        return found;
    }

    static JsonObject view(TileWebInterface tile, JsonObject parameters) throws Exception {
        return view(
            tile.getProxy()
                .getGrid(),
            parameters);
    }

    static JsonObject view(IGrid grid, JsonObject parameters) {
        String query = WebJson.text(parameters, "q", "");
        int offset = WebJson.integer(parameters, "offset", 0, 0, 4096);
        int limit = WebJson.integer(parameters, "limit", 20, 1, 80);
        List<Map.Entry<String, TileLevelMaintainer>> entries = new ArrayList<>(providers(grid).entrySet());
        entries.sort(Comparator.comparing(entry -> name(entry.getValue()) + " " + location(entry.getValue())));
        JsonArray rows = new JsonArray();
        int total = 0;
        for (Map.Entry<String, TileLevelMaintainer> entry : entries) {
            // Normal polling only describes the visible page, never every requester's resources.
            if (query.isEmpty() && (total < offset || rows.size() >= limit)) {
                total++;
                continue;
            }
            TileLevelMaintainer requester = entry.getValue();
            String name = name(requester), location = location(requester);
            boolean match = WebSearch.matches(name + " " + location, query);
            JsonArray slots = new JsonArray();
            for (int slot = 0; slot < TileLevelMaintainer.REQ_COUNT; slot++) {
                JsonObject row = slot(requester, slot);
                if (row.has("item") && WebCatalog.matches(row.getAsJsonObject("item"), query)) match = true;
                slots.add(row);
            }
            if (!match) continue;
            JsonObject row = new JsonObject();
            row.addProperty("id", entry.getKey());
            row.addProperty("name", name);
            row.addProperty("location", location);
            row.addProperty("dimension", requester.getWorldObj().provider.dimensionId);
            row.addProperty(
                "active",
                requester.getActionableNode() != null && requester.getActionableNode()
                    .isActive());
            row.add("slots", slots);
            if (total >= offset && rows.size() < limit) rows.add(row);
            total++;
        }
        JsonObject result = new JsonObject();
        result.add("requesters", rows);
        result.addProperty("total", total);
        return result;
    }

    private static String name(TileLevelMaintainer requester) {
        return requester.hasCustomName() ? requester.getCustomName()
            .replaceAll("§.", "") : "ME 请求器";
    }

    private static String location(TileLevelMaintainer requester) {
        return requester.xCoord + ", " + requester.yCoord + ", " + requester.zCoord;
    }

    static JsonObject slot(TileLevelMaintainer requester, int index) {
        TileLevelMaintainer.RequestInfo info = requester.requests[index];
        JsonObject row = new JsonObject();
        row.addProperty("slot", index);
        String key = "";
        if (info != null) {
            JsonObject item = AeWebResources.describe(info.getAEStack(), 1);
            key = item.get("key")
                .getAsString();
            row.add("item", item);
            row.addProperty("quantity", Long.toString(info.getQuantity()));
            row.addProperty("batch", Long.toString(info.getBatchSize()));
            row.addProperty("enabled", info.isEnable());
            row.addProperty(
                "state",
                info.getState()
                    .name());
        }
        row.addProperty("revision", revision(info, key));
        return row;
    }

    private static String revision(TileLevelMaintainer.RequestInfo info, String key) {
        String config = info == null ? "empty"
            : key + ":" + info.getQuantity() + ":" + info.getBatchSize() + ":" + info.isEnable();
        return PresentationData.hash(config.getBytes(StandardCharsets.UTF_8));
    }

    static JsonObject update(TileWebInterface tile, JsonObject input) throws Exception {
        TileLevelMaintainer requester = providers(
            tile.getProxy()
                .getGrid()).get(WebJson.text(input, "requester", ""));
        if (requester == null) throw new WebFailure(409, "requester_unavailable");
        int index = WebJson.integer(input, "slot", -1, 0, TileLevelMaintainer.REQ_COUNT - 1);
        if (index < 0) throw new WebFailure(400, "invalid_request");
        return updateSlot(requester, index, input);
    }

    static JsonObject updateSlot(TileLevelMaintainer requester, int index, JsonObject input) {
        JsonObject before = slot(requester, index);
        if (!before.get("revision")
            .getAsString()
            .equals(WebJson.text(input, "revision", ""))) throw new WebFailure(409, "requester_changed");
        String operation = WebJson.text(input, "operation", "save");
        if (!operation.equals("save") && !operation.equals("clear")) throw new WebFailure(400, "invalid_request");
        long quantity = operation.equals("clear") ? 0 : amount(WebJson.text(input, "quantity", ""));
        long batch = operation.equals("clear") ? 0 : amount(WebJson.text(input, "batch", ""));
        boolean enabled = WebJson.bool(input, "enabled", false);
        String key = operation.equals("clear") ? "" : WebJson.text(input, "key", "");
        String previousKey = before.has("item") ? before.getAsJsonObject("item")
            .get("key")
            .getAsString() : "";
        boolean replacing = !key.equals(previousKey);
        TileLevelMaintainer.RequestInfo info = requester.requests[index];
        // Replacing a resource must not orphan the native requester's in-flight calculation/link.
        Object job = WebCatalog.field(info, "job");
        if (replacing && info != null
            && (!requester.isDone(index) || job instanceof Future && !((Future<?>) job).isDone()))
            throw new WebFailure(409, "requester_busy");
        IAEStack<?> stack = null;
        if (!operation.equals("clear")) {
            if (key.isEmpty()) throw new WebFailure(400, "item_not_found");
            if (replacing) stack = AeWebResources.stack(key);
        }
        if (operation.equals("clear")) requester.updateStack(index, null);
        else {
            if (replacing) requester.updateStack(index, stack);
            requester.updateQuantity(index, quantity);
            requester.updateBatchSize(index, batch);
            requester.updateStatus(index, enabled);
        }
        requester.markDirty();
        JsonObject result = new JsonObject();
        result.addProperty("ok", true);
        result.add("slot", slot(requester, index));
        return result;
    }

    static long amount(String value) {
        if (!value.matches("0|[1-9][0-9]{0,18}")) throw new WebFailure(400, "invalid_requester_amount");
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new WebFailure(400, "invalid_requester_amount");
        }
    }
}
