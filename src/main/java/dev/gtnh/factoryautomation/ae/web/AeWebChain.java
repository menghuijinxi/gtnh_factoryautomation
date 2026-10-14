package dev.gtnh.factoryautomation.ae.web;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEStack;
import appeng.crafting.v2.CraftingJobV2;
import appeng.crafting.v2.CraftingRequest;
import appeng.crafting.v2.resolvers.CraftableItemResolver.CraftFromPatternTask;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebJson;
import dev.gtnh.portprobe.api.web.WebPresentation;
import dev.gtnh.portprobe.api.web.WebUser;

/** The actual resolver tree is recorded before submission; current patterns are a separate mode. */
final class AeWebChain {

    private final Map<String, JsonObject> nodes = new LinkedHashMap<>();
    private final JsonArray edges = new JsonArray();
    private final Set<CraftingRequest> visited = Collections
        .newSetFromMap(new IdentityHashMap<CraftingRequest, Boolean>());
    private boolean complete = true;

    private String node(IAEStack<?> stack) {
        JsonObject row = AeWebServer.describe(stack, stack.getStackSize());
        String key = row.get("key")
            .getAsString();
        if (nodes.size() < 512) nodes.putIfAbsent(key, row);
        else complete = false;
        return key;
    }

    private void edge(String from, String to, String pattern, long amount) {
        if (edges.size() >= 1024) {
            complete = false;
            return;
        }
        JsonObject edge = new JsonObject();
        edge.addProperty("from", from);
        edge.addProperty("to", to);
        edge.addProperty("pattern", pattern);
        edge.addProperty("amount", Long.toString(amount));
        edges.add(edge);
    }

    private void walk(CraftingRequest request, int depth) {
        if (depth > 48 || visited.size() >= 512) {
            complete = false;
            return;
        }
        if (!visited.add(request)) return;
        node(request.stack);
        for (CraftingRequest.UsedResolverEntry entry : request.usedResolvers) {
            node(entry.resolvedStack);
            if (entry.task instanceof CraftFromPatternTask) {
                CraftFromPatternTask craft = (CraftFromPatternTask) entry.task;
                String pattern = WebCatalog.key(craft.pattern.getPattern());
                if (craft.isComplex) complete = false;
                for (CraftingRequest child : craft.getChildRequests()) {
                    walk(child, depth + 1);
                    if (child.usedResolvers.isEmpty())
                        edge(node(child.stack), node(entry.resolvedStack), pattern, child.stack.getStackSize());
                    else for (CraftingRequest.UsedResolverEntry ingredient : child.usedResolvers) edge(
                        node(ingredient.resolvedStack),
                        node(entry.resolvedStack),
                        pattern,
                        ingredient.resolvedStack.getStackSize());
                }
            }
        }
    }

    private JsonObject result(String mode) {
        JsonObject result = new JsonObject();
        result.addProperty("mode", mode);
        result.addProperty("complete", complete);
        result.addProperty("notice", complete ? "" : "仅展示已取得的关系，复杂替代或超出展示上限的分支未完整展开。");
        JsonArray array = new JsonArray();
        for (JsonObject row : nodes.values()) array.add(row);
        result.add("nodes", array);
        result.add("edges", edges);
        return result;
    }

    static JsonObject snapshot(ICraftingJob job) {
        AeWebChain graph = new AeWebChain();
        if (job instanceof CraftingJobV2 && ((CraftingJobV2<?>) job).originalRequest != null)
            graph.walk(((CraftingJobV2<?>) job).originalRequest, 0);
        else {
            graph.node(job.getOutput());
            graph.complete = false;
        }
        return graph.result("actual");
    }

    static JsonObject remaining(appeng.me.cluster.implementations.CraftingCPUCluster cpu) {
        Object tasks = WebCatalog.field(cpu, appeng.me.cluster.implementations.CraftingCPUCluster.class, "tasks");
        if (!(tasks instanceof Map)) throw new WebFailure(409, "plan_expired");
        AeWebChain graph = new AeWebChain();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) tasks).entrySet()) {
            if (!(entry.getKey() instanceof ICraftingPatternDetails)) continue;
            Object value = WebCatalog.field(entry.getValue(), "value");
            if (!(value instanceof Number) || ((Number) value).longValue() <= 0) continue;
            graph.pattern((ICraftingPatternDetails) entry.getKey(), ((Number) value).longValue());
        }
        graph.complete = false;
        JsonObject out = graph.result("remaining");
        out.addProperty("notice", "读取此 CPU 尚未完成的任务样板关系；已完成步骤和具体矿辞替代无法还原。连线数量为剩余任务用量，节点显示样板单次用量。");
        return out;
    }

    private void pattern(ICraftingPatternDetails pattern, long crafts) {
        String key = WebCatalog.key(pattern.getPattern());
        for (IAEStack<?> in : pattern.getCondensedAEInputs()) for (IAEStack<?> out : pattern.getCondensedAEOutputs()) {
            long count = in.getStackSize();
            long amount = count > 0 && crafts > Long.MAX_VALUE / count ? Long.MAX_VALUE : count * crafts;
            edge(node(in), node(out), key, amount);
        }
    }

    static JsonObject view(WebUser user, TileWebInterface tile, JsonObject parameters) throws Exception {
        String center = WebJson.text(parameters, "key", ""), mode = WebJson.text(parameters, "mode", "actual");
        JsonObject all;
        if (mode.equals("patterns")) {
            AeWebChain graph = new AeWebChain();
            java.util.List<ICraftingPatternDetails> allPatterns = new java.util.ArrayList<>();
            Set<ICraftingPatternDetails> seen = Collections
                .newSetFromMap(new IdentityHashMap<ICraftingPatternDetails, Boolean>());
            for (java.util.List<ICraftingPatternDetails> patterns : AeWebServer.crafting(tile)
                .getCraftingMultiPatterns()
                .values())
                for (ICraftingPatternDetails pattern : patterns) if (seen.add(pattern)) allPatterns.add(pattern);
            java.util.Set<String> frontier = new java.util.HashSet<>();
            frontier.add(center);
            Set<ICraftingPatternDetails> included = Collections
                .newSetFromMap(new IdentityHashMap<ICraftingPatternDetails, Boolean>());
            for (int depth = 0; depth < 2; depth++) {
                java.util.Set<String> next = new java.util.HashSet<>(frontier);
                for (ICraftingPatternDetails pattern : allPatterns) {
                    if (included.contains(pattern)) continue;
                    boolean touches = false;
                    for (IAEStack<?> stack : pattern.getCondensedAEInputs()) if (frontier.contains(
                        AeWebServer.describe(stack, 0)
                            .get("key")
                            .getAsString()))
                        touches = true;
                    for (IAEStack<?> stack : pattern.getCondensedAEOutputs()) if (frontier.contains(
                        AeWebServer.describe(stack, 0)
                            .get("key")
                            .getAsString()))
                        touches = true;
                    if (!touches) continue;
                    included.add(pattern);
                    graph.pattern(pattern, 1);
                    next.addAll(graph.nodes.keySet());
                    if (graph.edges.size() >= 1024) break;
                }
                frontier = next;
                if (graph.edges.size() >= 1024) break;
            }
            all = graph.result("patterns");
            all.addProperty("notice", "当前网络样板的可用关系，不代表某次任务实际采用的材料。");
        } else if (mode.equals("actual")) {
            try {
                all = AeWebOrders.chain(user, tile, WebJson.text(parameters, "task", ""));
            } catch (WebFailure missing) {
                if (!missing.getMessage()
                    .equals("plan_expired")) throw missing;
                AeWebChain empty = new AeWebChain();
                empty.complete = false;
                all = empty.result("actual");
                all.addProperty("notice", "这项任务没有网页保存的原始计划，无法还原完整实际合成链。可切换查看当前样板关系。");
            }
        } else throw new WebFailure(400, "invalid_request");
        all.addProperty("center", center);
        String query = WebJson.text(parameters, "q", "");
        for (JsonElement element : all.getAsJsonArray("nodes")) {
            JsonObject item = element.getAsJsonObject();
            if (item.has("presentationKey")) WebPresentation.decorate(
                item.get("presentationKey")
                    .getAsString(),
                item);
            item.addProperty("matches", WebCatalog.matches(item, query));
        }
        return all;
    }
}
