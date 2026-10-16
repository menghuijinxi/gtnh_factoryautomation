package dev.gtnh.portprobe.api.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Search members first, collapse native NEI groups second, paginate last. */
final class CatalogSearch {

    private final String query, normalized, groupId;
    private final int page, limit, end;
    private final boolean grouped;
    private final Map<String, Group> groups = new LinkedHashMap<>();
    private final List<Group> ordered = new ArrayList<>();
    private final List<JsonObject> exact = new ArrayList<>(), other = new ArrayList<>();
    private int total, matchedTotal, exactCount, exactSingletons, otherSingletons;

    CatalogSearch(JsonObject parameters) {
        query = WebJson.text(parameters, "q", "");
        normalized = WebSearch.normalize(query);
        groupId = WebJson.text(parameters, "group", "");
        grouped = "true".equals(WebJson.text(parameters, "grouped", "false")) && groupId.isEmpty();
        page = WebJson.integer(parameters, "page", 0, 0, 100000);
        limit = WebJson.integer(parameters, "limit", 60, 1, 100);
        end = (page + 1) * limit;
    }

    void add(JsonObject row) {
        JsonObject group = row.has("catalogGroup") ? row.getAsJsonObject("catalogGroup") : null;
        String id = group == null ? "" : WebJson.text(group, "id", "");
        if (!groupId.isEmpty() && !groupId.equals(id) || !WebCatalog.matches(row, query)) return;
        matchedTotal++;
        boolean precise = !normalized.isEmpty()
            && (normalized.equals(WebSearch.normalize(WebJson.text(row, "name", "")))
                || normalized.equals(WebSearch.normalize(WebJson.text(row, "registry", ""))));
        if (!grouped) {
            retain(row, precise);
            return;
        }
        if (id.isEmpty()) {
            total++;
            if (precise) exactCount++;
            // Uncollapsed items need only the requested page prefix in each rank.
            int position = precise ? exactSingletons++ : otherSingletons++;
            if (position < end) ordered.add(new Group(row, precise));
            return;
        }
        Group existing = groups.get(id);
        if (existing == null) {
            Group created = new Group(row, precise);
            groups.put(id, created);
            ordered.add(created);
            total++;
            if (precise) exactCount++;
        } else {
            existing.count++;
            if (precise && !existing.precise) {
                existing.row = row;
                existing.precise = true;
                exactCount++;
            }
        }
    }

    private void retain(JsonObject row, boolean precise) {
        total++;
        if (precise) exactCount++;
        append(row, precise);
    }

    private void append(JsonObject row, boolean precise) {
        List<JsonObject> target = precise ? exact : other;
        if (target.size() < end) target.add(row);
    }

    JsonObject result() {
        for (Group group : ordered) {
            if (group.count > 1) {
                JsonObject metadata = group.row.getAsJsonObject("catalogGroup");
                metadata.addProperty("count", group.count);
                group.row.addProperty("grouped", true);
            }
            append(group.row, group.precise);
        }
        JsonArray rows = new JsonArray();
        for (int index = page * limit; index < Math.min(total, end); index++)
            rows.add(index < exactCount ? exact.get(index) : other.get(index - exactCount));
        JsonObject output = new JsonObject();
        output.add("items", rows);
        output.addProperty("total", total);
        output.addProperty("matchedTotal", matchedTotal);
        output.addProperty("page", page);
        output.addProperty("limit", limit);
        return output;
    }

    private static final class Group {

        JsonObject row;
        boolean precise;
        int count = 1;

        Group(JsonObject row, boolean precise) {
            this.row = row;
            this.precise = precise;
        }
    }
}
