package dev.gtnh.portprobe.api.web;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.util.Collections;

import org.junit.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.gtnh.webaccount.PresentationData;

public class CatalogGroupingTest {

    private static final String POWDERS = PresentationData.hash("native-dust-filter".getBytes(StandardCharsets.UTF_8));
    private static final String GASES = PresentationData.hash("native-fluid-filter".getBytes(StandardCharsets.UTF_8));

    private JsonObject parameters(String query, int page, int limit, String group) {
        JsonObject input = new JsonObject();
        input.addProperty("q", query);
        input.addProperty("page", page);
        input.addProperty("limit", limit);
        input.addProperty("grouped", "true");
        input.addProperty("group", group);
        return input;
    }

    private JsonObject row(String name, String key, String group) {
        JsonObject value = new JsonObject();
        value.addProperty("name", name);
        value.addProperty("key", key);
        value.addProperty("registry", "fixture:" + key);
        if (!group.isEmpty()) {
            JsonObject metadata = new JsonObject();
            metadata.addProperty("id", group);
            metadata.addProperty("name", "");
            value.add("catalogGroup", metadata);
        }
        return value;
    }

    private JsonObject search(JsonObject input) {
        CatalogSearch search = new CatalogSearch(input);
        for (int i = 0; i < 420; i++) {
            search.add(row("\u6c1f\u5316\u94a0\u7c89 " + i, "dust" + i, POWDERS));
            if (i < 25) search.add(row("\u6c1f\u5316\u6c14\u4f53 " + i, "gas" + i, GASES));
        }
        search.add(row("\u6c34", "water", GASES));
        search.add(row("\u6c1f", "fluorine", GASES));
        search.add(row("\u6c1f\u5316\u7ec4\u4ef6", "component", ""));
        return search.result();
    }

    @Test
    public void hundredsOfInterleavedVariantsCollapseBeforeEitherPageSize() {
        for (int limit : new int[] { 12, 60 }) {
            JsonObject result = search(parameters("\u6c1f", 0, limit, ""));
            assertEquals(
                3,
                result.get("total")
                    .getAsInt());
            assertEquals(
                447,
                result.get("matchedTotal")
                    .getAsInt());
            JsonArray rows = result.getAsJsonArray("items");
            assertEquals(3, rows.size());
            assertEquals(
                "fluorine",
                rows.get(0)
                    .getAsJsonObject()
                    .get("key")
                    .getAsString());
            assertEquals(
                26,
                rows.get(0)
                    .getAsJsonObject()
                    .getAsJsonObject("catalogGroup")
                    .get("count")
                    .getAsInt());
            assertEquals(
                420,
                rows.get(1)
                    .getAsJsonObject()
                    .getAsJsonObject("catalogGroup")
                    .get("count")
                    .getAsInt());
            assertEquals(
                0,
                search(parameters("\u6c1f", 1, limit, "")).getAsJsonArray("items")
                    .size());
        }
    }

    @Test
    public void collapsingDoesNotPushAnEarlyGroupBehindUnrelatedSingletons() {
        CatalogSearch search = new CatalogSearch(parameters("", 0, 12, ""));
        search.add(row("First gas", "first-gas", GASES));
        for (int i = 0; i < 1000; i++) search.add(row("Item " + i, "item" + i, ""));
        search.add(row("Last gas", "last-gas", GASES));
        assertEquals(
            "first-gas",
            search.result()
                .getAsJsonArray("items")
                .get(0)
                .getAsJsonObject()
                .get("key")
                .getAsString());
    }

    @Test
    public void expansionKeepsTheQueryAndPaginatesOnlyMatchingMembers() {
        JsonObject result = search(parameters("\u6c1f", 2, 12, GASES));
        assertEquals(
            26,
            result.get("total")
                .getAsInt());
        JsonArray rows = result.getAsJsonArray("items");
        assertEquals(2, rows.size());
        assertEquals(
            "gas23",
            rows.get(0)
                .getAsJsonObject()
                .get("key")
                .getAsString());
        assertEquals(
            "gas24",
            rows.get(1)
                .getAsJsonObject()
                .get("key")
                .getAsString());
        for (com.google.gson.JsonElement value : rows) assertFalse(
            value.getAsJsonObject()
                .has("grouped"));
        result = search(parameters("\u6c34", 0, 12, ""));
        assertEquals(
            1,
            result.get("total")
                .getAsInt());
        assertFalse(
            result.getAsJsonArray("items")
                .get(0)
                .getAsJsonObject()
                .has("grouped"));
        assertEquals(
            0,
            search(parameters("\u6c1f", 0, 12, POWDERS + "0")).get("total")
                .getAsInt());
    }

    @Test
    public void ungroupedCallersStillSeeEveryVariantAndMatchingIsNotBroadenedByGroupNames() {
        JsonObject input = parameters("\u6c1f", 0, 12, "");
        input.remove("grouped");
        assertEquals(
            447,
            search(input).get("total")
                .getAsInt());
        CatalogSearch search = new CatalogSearch(parameters("unrelated", 0, 12, ""));
        JsonObject row = row("\u6c1f", "fluorine", GASES);
        row.getAsJsonObject("catalogGroup")
            .addProperty("name", "unrelated");
        search.add(row);
        assertEquals(
            0,
            search.result()
                .get("total")
                .getAsInt());
    }

    @Test
    public void optionalNativeGroupMetadataRoundTripsWithoutChangingLegacyHashes() throws Exception {
        PresentationData legacy = new PresentationData("Fluorine", Collections.emptyList());
        assertFalse(
            legacy.json()
                .has("groupId"));
        assertEquals(legacy.textHash, PresentationData.parse(legacy.json()).textHash);
        PresentationData grouped = new PresentationData("Fluorine", Collections.emptyList(), GASES, "\u6d41\u4f53");
        PresentationData parsed = PresentationData.parse(grouped.json());
        assertEquals(GASES, parsed.groupId);
        assertEquals("\u6d41\u4f53", parsed.groupName);
        assertNotEquals(legacy.textHash, parsed.textHash);
        try {
            new PresentationData("Fluorine", Collections.emptyList(), "unbounded-id", "");
            fail("Only bounded stable group identities are accepted");
        } catch (IllegalArgumentException expected) {
            assertEquals("invalid_presentation", expected.getMessage());
        }
    }
}
