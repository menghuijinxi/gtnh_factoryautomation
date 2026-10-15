package dev.gtnh.factoryautomation.ae.web;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.config.CraftingAllow;
import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.CraftingItemList;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.api.util.CraftCancelListener;
import appeng.api.util.CraftCompleteListener;
import appeng.crafting.MECraftingInventory;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.util.item.AEItemStack;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebJson;
import dev.gtnh.portprobe.api.web.WebOrders;
import dev.gtnh.portprobe.api.web.WebPresentation;
import dev.gtnh.portprobe.api.web.WebSearch;
import dev.gtnh.portprobe.api.web.WebUser;

final class AeWebOrders {

    private static final Map<String, Plan> plans = new LinkedHashMap<>();
    private static final Map<String, Order> orders = new LinkedHashMap<>();
    private static boolean loaded;

    static final class Plan {

        String id = UUID.randomUUID()
            .toString();
        WebUser user;
        String device;
        IGrid grid;
        long expires = System.currentTimeMillis() + 300000;
        Future<ICraftingJob> future;
        ICraftingJob job;
        JsonObject data;
        JsonObject chain;
        String reservedOrder;
    }

    static final class Order {

        JsonObject data;
        Plan plan;
        CompletableFuture<Void> durable;
        ICraftingLink link;
        ICraftingCPU cpu;
    }

    /** AE persists listeners with its CPU. Only IDs may be captured, never a plan, world or player. */
    private static final class TerminalListener implements CraftCompleteListener, CraftCancelListener {

        private static final long serialVersionUID = 1L;
        private final String orderId;
        private final String linkId;

        private TerminalListener(Order order) {
            orderId = value(order.data, "id");
            linkId = order.link.getCraftingID();
        }

        @Override
        public void apply(IAEStack<?> output, long amount, long elapsed) {
            Order order = current();
            if (order == null) return;
            order.data.addProperty("elapsed", Long.toString(elapsed));
            if (WebJson.bool(order.data, "merged", false) && value(order.data, "mergedInto").isEmpty()
                && order.data.has("output")
                && amount > 0)
                order.data.getAsJsonObject("output")
                    .addProperty("count", Long.toString(amount));
            finish(order, "completed");
        }

        @Override
        public void run() {
            Order order = current();
            if (order != null) finish(order, "cancelled");
        }

        private Order current() {
            Order order = orders.get(orderId);
            return order != null && value(order.data, "link").equals(linkId) && !terminal(value(order.data, "status"))
                ? order
                : null;
        }
    }

    static void start() {
        clear();
    }

    static void clear() {
        for (Plan plan : plans.values()) if (plan.future != null) plan.future.cancel(true);
        plans.clear();
        orders.clear();
        loaded = false;
    }

    static JsonObject copy(JsonObject value) {
        return new JsonParser().parse(value.toString())
            .getAsJsonObject();
    }

    static String value(JsonObject data, String key) {
        return data.has(key) ? data.get(key)
            .getAsString() : "";
    }

    private static boolean sameNetwork(Order order, TileWebInterface tile) {
        try {
            if (order.plan != null && order.plan.grid != tile.getProxy()
                .getGrid()) return false;
            if (order.plan == null && !value(order.data, "grid").equals(
                tile.getProxy()
                    .getGrid()
                    .getId()
                    .toString()))
                return false;
        } catch (Exception unavailable) {
            return false;
        }
        if (value(order.data, "device").equals(tile.id.toString())) return true;
        TileWebInterface origin = AeWebServer.tiles.get(value(order.data, "device"));
        try {
            return origin != null && origin.getProxy()
                .getGrid()
                == tile.getProxy()
                    .getGrid();
        } catch (Exception unavailable) {
            return false;
        }
    }

    static JsonObject begin(WebUser user, TileWebInterface tile, JsonObject input) throws Exception {
        long userPlans = plans.values()
            .stream()
            .filter(p -> p.user.uuid.equals(user.uuid) && !p.future.isDone())
            .count();
        if (userPlans >= 2 || plans.size() >= 128) throw new WebFailure(429, "web_busy");
        String key = WebJson.text(input, "key", "");
        int amount = WebJson.integer(input, "amount", 1, 1, 1000000000);
        Plan plan = new Plan();
        plan.user = user;
        plan.device = tile.id.toString();
        plan.grid = tile.getProxy()
            .getGrid();
        plan.future = AeWebServer.crafting(tile)
            .beginCraftingJob(
                tile.getWorldObj(),
                plan.grid,
                AeWebServer.source(user, tile),
                AEItemStack.create(WebCatalog.stack(key))
                    .setStackSize(amount),
                null);
        if (plan.future == null) throw new WebFailure(503, "calculation_unavailable");
        plans.put(plan.id, plan);
        JsonObject row = new JsonObject();
        row.addProperty("id", plan.id);
        row.addProperty("status", "calculating");
        return row;
    }

    private static Plan owned(WebUser user, TileWebInterface tile, String id) throws Exception {
        Plan plan = plans.get(id);
        if (plan == null || !plan.user.uuid.equals(user.uuid)
            || !plan.device.equals(tile.id.toString())
            || plan.grid != tile.getProxy()
                .getGrid()
            || plan.expires < System.currentTimeMillis()) throw new WebFailure(409, "plan_expired");
        return plan;
    }

    static JsonObject plan(WebUser user, TileWebInterface tile, JsonObject parameters) throws Exception {
        Plan plan = owned(user, tile, WebJson.text(parameters, "id", ""));
        if (!plan.future.isDone()) {
            JsonObject result = new JsonObject();
            result.addProperty("id", plan.id);
            result.addProperty("status", "calculating");
            return result;
        }
        if (plan.data == null) {
            try {
                plan.job = plan.future.get();
            } catch (Exception error) {
                throw new WebFailure(409, "calculation_failed");
            }
            if (plan.job == null) throw new WebFailure(409, "calculation_failed");
            JsonObject data = new JsonObject();
            data.addProperty("id", plan.id);
            data.addProperty("status", "ready");
            data.addProperty("simulation", plan.job.isSimulation());
            data.addProperty("bytes", Long.toString(plan.job.getByteTotal()));
            data.add(
                "output",
                AeWebServer.describe(
                    plan.job.getOutput(),
                    plan.job.getOutput()
                        .getStackSize()));
            data.addProperty("error", plan.job.getErrorMessage());
            populateMaterials(data, plan.job);
            plan.chain = AeWebChain.snapshot(plan.job);
            plan.data = data;
        }
        String query = WebJson.text(parameters, "q", "")
            .trim();
        boolean missingOnly = WebJson.text(parameters, "filter", "all")
            .equals("missing");
        JsonObject result;
        if (!query.isEmpty() || missingOnly) {
            JsonObject summary = new JsonObject();
            for (Map.Entry<String, com.google.gson.JsonElement> entry : plan.data.entrySet()) if (!entry.getKey()
                .equals("materials")) summary.add(entry.getKey(), entry.getValue());
            result = copy(summary);
            // Search the immutable job before limiting rows; this never starts another calculation or takes stock.
            populateMaterials(result, plan.job, query, missingOnly);
        } else {
            result = copy(plan.data);
            for (com.google.gson.JsonElement element : result.getAsJsonArray("materials")) {
                JsonObject row = element.getAsJsonObject();
                WebPresentation.decorate(value(row, "presentationKey"), row);
            }
        }
        result.add("cpus", AeWebServer.cpuRows(tile, plan.job));
        return result;
    }

    static void populateMaterials(JsonObject data, ICraftingJob<?> job) {
        populateMaterials(data, job, "", false);
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    static void populateMaterials(JsonObject data, ICraftingJob<?> job, String query, boolean missingOnly) {
        IItemList<IAEStack<?>> list = AEApi.instance()
            .storage()
            .createAEStackList();
        job.populatePlan(list);
        boolean simulation = job.isSimulation();
        MECraftingInventory storage = job.getStorageAtBeginning();
        boolean known = !simulation || storage != null;
        List<JsonObject> missingRows = new ArrayList<>(), otherRows = new ArrayList<>();
        int total = 0, missingTypes = 0, matched = 0, matchedMissing = 0;
        for (IAEStack<?> stack : list) {
            total++;
            long required = Math.max(0, stack.getStackSize()), stored = required;
            if (simulation && storage != null && required > 0) {
                // Match ContainerCraftConfirm: consult the job's immutable starting snapshot, never live stock.
                // SIMULATE and a reset copy preserve both the snapshot and populated plan for CPU submission.
                IAEStack request = stack.copy();
                request.reset();
                request.setStackSize(required);
                IAEStack<?> available = storage.extractItems(request, Actionable.SIMULATE);
                stored = available == null ? 0 : Math.max(0, Math.min(required, available.getStackSize()));
            }
            long missing = known ? required - stored : 0;
            long craft = Math.max(0, stack.getCountRequestable());
            if (missing > 0) missingTypes++;
            if (missingOnly && missing <= 0) continue;
            List<JsonObject> rows = missing > 0 ? missingRows : otherRows;
            if (query.isEmpty()) {
                matched++;
                if (missing > 0) matchedMissing++;
                if (rows.size() >= 2048) continue;
            }
            JsonObject row = AeWebServer.describe(stack, required);
            if (!query.isEmpty()) {
                if (!WebCatalog.matches(row, query)) continue;
                matched++;
                if (missing > 0) matchedMissing++;
                if (rows.size() >= 2048) continue;
            }
            row.addProperty("required", Long.toString(required));
            if (known) row.addProperty("stored", Long.toString(stored));
            row.addProperty("craft", Long.toString(craft));
            // The native confirmation view only shows stock usage for a pure, fully stocked ingredient.
            // Read AE's own operation count; output quantity is not enough to infer pattern execution rounds.
            if (craft > 0 && stack.getCountRequestableCrafts() > 0)
                row.addProperty("craftRounds", Long.toString(stack.getCountRequestableCrafts()));
            if (known && stored > 0 && craft == 0 && missing == 0 && storage != null) {
                IAEStack request = stack.copy();
                request.reset();
                request.setStackSize(Long.MAX_VALUE);
                IAEStack<?> available = storage.extractItems(request, Actionable.SIMULATE);
                if (available != null && available.getStackSize() > 0) {
                    row.addProperty("available", Long.toString(available.getStackSize()));
                    row.addProperty("usedPercent", Math.min(100.0, (double) stored * 100.0 / available.getStackSize()));
                }
            }
            row.addProperty("missing", missing > 0);
            if (known) row.addProperty("missingAmount", Long.toString(missing));
            rows.add(row);
        }
        JsonArray materials = new JsonArray();
        // Bound the response while reserving all visible slots for shortages before other ingredients.
        for (JsonObject row : missingRows) materials.add(row);
        for (JsonObject row : otherRows) {
            if (materials.size() >= 2048) break;
            materials.add(row);
        }
        data.add("materials", materials);
        data.addProperty("materialTypes", total);
        data.addProperty("matchedMaterialTypes", matched);
        data.addProperty("missingTypes", missingTypes);
        data.addProperty("missingKnown", known);
        data.addProperty("truncated", matched > materials.size());
        data.addProperty("missingTruncated", matchedMissing > missingRows.size());
    }

    static JsonObject submit(WebUser user, TileWebInterface tile, JsonObject input) throws Exception {
        String request = WebJson.text(input, "requestId", "");
        if (!request.matches("[a-f0-9-]{36}")) throw new WebFailure(400, "invalid_request");
        String id = user.uuid + ":" + request;
        Order previous = orders.get(id);
        if (previous != null) {
            if (!sameNetwork(previous, tile)) throw new WebFailure(409, "request_conflict");
            return copy(previous.data);
        }
        if (orders.size() >= 10000) throw new WebFailure(429, "order_history_full");
        Plan plan = owned(user, tile, WebJson.text(input, "plan", ""));
        if (plan.reservedOrder != null) throw new WebFailure(409, "plan_already_submitted");
        if (plan.data == null || plan.job == null || plan.job.isSimulation())
            throw new WebFailure(409, "plan_not_ready");
        ICraftingCPU cpu = AeWebServer.cpu(tile, WebJson.text(input, "cpu", ""));
        String craftingId = WebJson.text(input, "craftingId", "");
        validateCpu(plan.job, cpu, craftingId);
        Order order = new Order();
        order.plan = plan;
        order.cpu = cpu;
        order.data = new JsonObject();
        order.data.addProperty("id", id);
        order.data.addProperty("device", tile.id.toString());
        order.data.addProperty(
            "grid",
            tile.getProxy()
                .getGrid()
                .getId()
                .toString());
        order.data.addProperty("owner", user.uuid.toString());
        order.data.addProperty("player", user.name);
        order.data.addProperty("plan", plan.id);
        order.data.addProperty("cpu", AeWebServer.cpuId(cpu));
        order.data.addProperty("mergeCraftingId", craftingId);
        Order parent = mergingParent(tile, cpu, craftingId);
        order.data.addProperty("taskId", parent == null ? id : value(parent.data, "id"));
        order.data.addProperty("created", System.currentTimeMillis());
        order.data.addProperty("status", "pending");
        order.data.add("output", plan.data.get("output"));
        order.data.add("chain", plan.chain);
        order.durable = WebOrders.write(order.data);
        plan.reservedOrder = id;
        orders.put(id, order);
        return copy(order.data);
    }

    /** Match the native confirmation screen, including storage already reserved by a standalone player job. */
    static boolean canSubmit(ICraftingJob<?> job, ICraftingCPU cpu) {
        if (job == null || cpu.getCraftingAllowMode() == CraftingAllow.ONLY_NONPLAYER
            || job.getByteTotal() < 0
            || cpu.getAvailableStorage() < job.getByteTotal()
            || !job.supportsCPUCluster(cpu)) return false;
        if (!cpu.isBusy()) return true;
        ICraftingLink link = activeLink(cpu);
        IAEStack<?> output = cpu.getFinalMultiOutput();
        long used = cpu.getUsedStorage();
        return link != null && link.isStandalone()
            && output != null
            && job.getOutput() != null
            && output.isSameType(job.getOutput())
            && used >= 0
            && used <= cpu.getAvailableStorage() - job.getByteTotal()
            && output.getStackSize() <= Long.MAX_VALUE - job.getOutput()
                .getStackSize();
    }

    static void validateCpu(ICraftingJob<?> job, ICraftingCPU cpu, String expectedCraftingId) {
        if (!canSubmit(job, cpu)) throw new WebFailure(409, "cpu_unavailable");
        ICraftingLink link = activeLink(cpu);
        // An idle CPU becoming busy, or a merged job ending/reusing its CPU during fsync, must not change the intent.
        if (cpu.isBusy()
            ? expectedCraftingId.isEmpty() || link == null || !expectedCraftingId.equals(link.getCraftingID())
            : !expectedCraftingId.isEmpty()) throw new WebFailure(409, "task_changed");
    }

    private static Order mergingParent(TileWebInterface tile, ICraftingCPU cpu, String craftingId) {
        if (craftingId.isEmpty()) return null;
        for (Order order : orders.values()) if (value(order.data, "mergedInto").isEmpty() && order.cpu == cpu
            && tracksCpu(order)
            && value(order.data, "link").equals(craftingId)
            && sameNetwork(order, tile)) return order;
        return null;
    }

    static void tick() {
        if (!loaded) {
            for (Map.Entry<String, JsonObject> row : WebOrders.restored()
                .entrySet()) {
                Order order = new Order();
                order.data = copy(row.getValue());
                String status = value(order.data, "status");
                if (status.equals("pending") || status.equals("running") || status.equals("paused"))
                    order.data.addProperty("status", "unknown");
                orders.put(row.getKey(), order);
            }
            loaded = true;
        }
        plans.values()
            .removeIf(p -> {
                if (p.expires >= System.currentTimeMillis()) return false;
                p.future.cancel(true);
                return true;
            });
        int processed = 0;
        for (Order order : orders.values()) {
            if (processed < 8 && order.durable != null && order.durable.isDone()) {
                processed++;
                CompletableFuture<Void> durable = order.durable;
                order.durable = null;
                boolean persisted = false;
                try {
                    durable.get();
                    persisted = true;
                    finishSubmit(order);
                } catch (Exception failed) {
                    order.data.addProperty(
                        "error",
                        !persisted ? "order_log_failed"
                            : failed instanceof WebFailure ? failed.getMessage() : "submit_failed");
                    state(order, "failed");
                    order.plan = null;
                    order.cpu = null;
                }
            }
            observe(order);
        }
    }

    private static void finishSubmit(Order order) throws Exception {
        TileWebInterface tile = AeWebServer.require(order.plan.user, order.plan.device, SecurityPermissions.CRAFT);
        if (tile.getProxy()
            .getGrid() != order.plan.grid || order.plan.expires < System.currentTimeMillis())
            throw new WebFailure(409, "plan_expired");
        if (!AeWebServer.crafting(tile)
            .getCpus()
            .contains(order.cpu)) throw new WebFailure(409, "cpu_unavailable");
        String craftingId = value(order.data, "mergeCraftingId");
        validateCpu(order.plan.job, order.cpu, craftingId);
        Order parent = mergingParent(tile, order.cpu, craftingId);
        order.link = AeWebServer.crafting(tile)
            .submitJob(order.plan.job, null, order.cpu, false, AeWebServer.source(order.plan.user, tile), false);
        if (order.link == null) throw new WebFailure(409, "submit_failed");
        order.data.addProperty("link", order.link.getCraftingID());
        if (!craftingId.isEmpty()) recordMerge(order, parent);
        state(order, order.cpu.isSuspended() ? "paused" : "running");
        watch(order);
        plans.remove(order.plan.id);
    }

    /** Each request keeps its own durable ID; the task list presents the shared native CPU job once. */
    static void recordMerge(Order order, Order parent) {
        Order task = parent == null ? order : parent;
        order.data.addProperty("merged", true);
        if (parent != null) {
            order.data.addProperty("mergedInto", value(parent.data, "id"));
            order.data.addProperty("taskId", value(parent.data, "id"));
            parent.data.addProperty("merged", true);
            JsonObject output = copy(parent.data.getAsJsonObject("output"));
            output.addProperty(
                "count",
                new java.math.BigInteger(value(output, "count"))
                    .add(new java.math.BigInteger(value(order.data.getAsJsonObject("output"), "count")))
                    .toString());
            parent.data.add("output", output);
        }
        task.data.addProperty("mergeCount", WebJson.integer(task.data, "mergeCount", 0, 0, 10000) + 1);
        JsonObject chain = new JsonObject();
        chain.addProperty("mode", "remaining");
        chain.addProperty("complete", false);
        chain.addProperty("notice", "此任务合并了多次下单；运行时展示 CPU 的剩余样板关系，未保存完整的合并方案。");
        JsonArray nodes = new JsonArray();
        nodes.add(task.data.get("output"));
        chain.add("nodes", nodes);
        chain.add("edges", new JsonArray());
        task.data.add("chain", chain);
        if (parent != null) state(parent, parent.cpu.isSuspended() ? "paused" : "running");
    }

    static void watch(Order order) {
        TerminalListener listener = new TerminalListener(order);
        order.cpu.addOnCompleteListener(listener);
        order.cpu.addOnCancelListener(listener);
    }

    static void observe(Order order) {
        if (order.link == null) return;
        if (order.link.isDone()) finish(order, "completed");
        else if (order.link.isCanceled()) finish(order, "cancelled");
        else if (order.cpu instanceof CraftingCPUCluster) {
            CraftingCPUCluster cpu = (CraftingCPUCluster) order.cpu;
            ICraftingLink current = cpu.getLastCraftingLink();
            // Standalone player links have no nexus: AE's markDone() leaves isDone() false.
            // Cancellation sets isCanceled(), while normal completion clears the CPU's link.
            if (order.link.isStandalone() && current == null && !cpu.isDestroyed() && !cpu.isBusy())
                finish(order, "completed");
            else if (current != null && !current.getCraftingID()
                .equals(order.link.getCraftingID())) {
                    order.data.addProperty("notice", "此 CPU 已运行其他任务，旧任务的最终状态无法确认；不会自动重新下单。");
                    finish(order, "unknown");
                }
        }
    }

    static boolean tracksCpu(Order order) {
        if (order.link == null || !(order.cpu instanceof CraftingCPUCluster) || terminal(value(order.data, "status")))
            return false;
        CraftingCPUCluster cpu = (CraftingCPUCluster) order.cpu;
        ICraftingLink current = cpu.getLastCraftingLink();
        return !cpu.isDestroyed() && current != null
            && current.getCraftingID()
                .equals(order.link.getCraftingID());
    }

    private static void finish(Order order, String status) {
        if (terminal(value(order.data, "status"))) return;
        if (status.equals("completed")) order.data.addProperty("remaining", "0");
        state(order, status);
        order.link = null;
        order.cpu = null;
        order.plan = null;
    }

    private static void state(Order order, String state) {
        order.data.addProperty("status", state);
        order.data.addProperty("updated", System.currentTimeMillis());
        WebOrders.write(order.data);
    }

    static JsonObject control(WebUser user, TileWebInterface tile, String action, JsonObject input) throws Exception {
        if (!AeWebServer.allowed(tile, user, SecurityPermissions.CRAFT)) throw new WebFailure(403, "forbidden");
        String id = WebJson.text(input, "id", "");
        Order order = orders.get(id);
        if (order != null) observe(order);
        ICraftingCPU target;
        if (order != null) {
            if (!sameNetwork(order, tile) || !tracksCpu(order)
                || !AeWebServer.crafting(tile)
                    .getCpus()
                    .contains(order.cpu))
                throw new WebFailure(409, "task_changed");
            target = order.cpu;
        } else {
            target = AeWebServer.cpu(tile, id);
        }
        ICraftingLink link = activeLink(target);
        // A CPU ID identifies the machine, not its current task. Reject stale page actions after reuse.
        if (link == null || !link.getCraftingID()
            .equals(WebJson.text(input, "craftingId", ""))) throw new WebFailure(409, "task_changed");
        CraftingCPUCluster cpu = (CraftingCPUCluster) target;
        JsonObject result = order == null ? new JsonObject() : copy(order.data);
        result.addProperty("id", id);
        result.addProperty("cpu", AeWebServer.cpuId(cpu));
        result.addProperty("craftingId", link.getCraftingID());
        if (action.equals("cancel")) {
            cpu.cancel();
            if (order != null) finish(order, "cancelled");
            result.addProperty("status", "cancelled");
        } else {
            cpu.setSuspended(!cpu.isSuspended());
            String status = cpu.isSuspended() ? "paused" : "running";
            if (order != null) state(order, status);
            result.addProperty("status", status);
        }
        return order == null ? result : copy(order.data);
    }

    private static ICraftingLink activeLink(ICraftingCPU cpu) {
        if (!(cpu instanceof CraftingCPUCluster) || !cpu.isBusy()) return null;
        CraftingCPUCluster cluster = (CraftingCPUCluster) cpu;
        if (cluster.isDestroyed()) return null;
        ICraftingLink link = cluster.getLastCraftingLink();
        return link == null || link.isDone() || link.isCanceled() ? null : link;
    }

    static JsonObject chain(WebUser user, TileWebInterface tile, String id) throws Exception {
        Order order = orders.get(id);
        if (order != null && sameNetwork(order, tile)) {
            Order parent = orders.get(value(order.data, "mergedInto"));
            if (parent != null && sameNetwork(parent, tile)) order = parent;
            if (WebJson.bool(order.data, "merged", false) && tracksCpu(order))
                return AeWebChain.remaining((CraftingCPUCluster) order.cpu);
            return copy(order.data.getAsJsonObject("chain"));
        }
        for (ICraftingCPU cpu : AeWebServer.crafting(tile)
            .getCpus())
            if (AeWebServer.cpuId(cpu)
                .equals(id) && cpu instanceof CraftingCPUCluster) return AeWebChain.remaining((CraftingCPUCluster) cpu);
        Plan plan = owned(user, tile, id);
        if (plan.chain == null) throw new WebFailure(409, "plan_not_ready");
        return copy(plan.chain);
    }

    static JsonObject tasks(WebUser user, TileWebInterface tile, JsonObject parameters) throws Exception {
        List<JsonObject> rows = new ArrayList<>();
        String query = WebJson.text(parameters, "q", "");
        String materialQuery = WebJson.text(parameters, "materialQ", "");
        String selected = WebJson.text(parameters, "selected", "");
        String taskFilter = WebJson.text(parameters, "taskFilter", "active");
        String materialFilter = WebJson.text(parameters, "materialFilter", "all");
        boolean canControl = AeWebServer.allowed(tile, user, SecurityPermissions.CRAFT);
        Map<ICraftingCPU, Order> tracked = new java.util.IdentityHashMap<>();
        for (Order order : orders.values()) if (sameNetwork(order, tile)) {
            observe(order);
            if (!value(order.data, "mergedInto").isEmpty()) continue;
            JsonObject row = copy(order.data);
            row.remove("chain");
            if (row.has("output")) row.add("output", presented(row.getAsJsonObject("output")));
            boolean attached = tracksCpu(order);
            row.addProperty("canControl", attached && canControl && activeLink(order.cpu) != null);
            if (attached) tracked.put(order.cpu, order);
            rows.add(row);
        }
        for (ICraftingCPU cpu : AeWebServer.crafting(tile)
            .getCpus()) if (cpu.isBusy()) {
                Order order = tracked.get(cpu);
                String id = order == null ? AeWebServer.cpuId(cpu) : value(order.data, "id");
                JsonObject row = order == null ? new JsonObject()
                    : rows.stream()
                        .filter(r -> value(r, "id").equals(id))
                        .findFirst()
                        .orElse(new JsonObject());
                row.addProperty("id", id);
                row.addProperty("cpu", AeWebServer.cpuId(cpu));
                row.addProperty("cpuName", cpu.getName());
                row.addProperty("status", cpu.isSuspended() ? "paused" : "running");
                row.addProperty("remaining", Long.toString(cpu.getRemainingItemCount()));
                row.addProperty("total", Long.toString(cpu.getStartItemCount()));
                row.addProperty("elapsed", Long.toString(cpu.getElapsedTime()));
                row.addProperty("player", cpu.getSourcePlayer());
                ICraftingLink link = activeLink(cpu);
                row.addProperty("canControl", canControl && link != null);
                if (link != null) row.addProperty("craftingId", link.getCraftingID());
                if (cpu.getFinalMultiOutput() != null) row.add(
                    "output",
                    AeWebServer.describe(
                        cpu.getFinalMultiOutput(),
                        cpu.getFinalMultiOutput()
                            .getStackSize()));
                if (order == null) rows.add(row);
                if (!query.isEmpty() && !headerMatches(row, query) && cpu instanceof CraftingCPUCluster) {
                    JsonArray candidates = materials((CraftingCPUCluster) cpu, query);
                    if (candidates.size() > 0) row.addProperty(
                        "matchedMaterial",
                        value(
                            candidates.get(0)
                                .getAsJsonObject(),
                            "name"));
                }
                if (id.equals(selected) && cpu instanceof CraftingCPUCluster) {
                    JsonArray filtered = new JsonArray();
                    for (com.google.gson.JsonElement element : materials((CraftingCPUCluster) cpu, materialQuery))
                        if (materialMatches(element.getAsJsonObject(), materialFilter)) filtered.add(element);
                    row.add("materials", filtered);
                }
            }
        if (!query.isEmpty()) rows.removeIf(row -> {
            if (headerMatches(row, query) || row.has("matchedMaterial")) return false;
            Order order = orders.get(value(row, "id"));
            if (order != null && order.data.has("chain")) {
                for (com.google.gson.JsonElement node : order.data.getAsJsonObject("chain")
                    .getAsJsonArray("nodes")) {
                    JsonObject material = presented(node.getAsJsonObject());
                    if (WebCatalog.matches(material, query)) {
                        row.addProperty("matchedMaterial", value(material, "name"));
                        return false;
                    }
                }
            }
            return true;
        });
        rows.removeIf(row -> !taskMatches(value(row, "status"), taskFilter));
        rows.sort(
            Comparator.comparingInt((JsonObject r) -> terminal(value(r, "status")) ? 1 : 0)
                .thenComparing(
                    Comparator.comparingLong(
                        (JsonObject r) -> r.has("created") ? r.get("created")
                            .getAsLong() : Long.MAX_VALUE)
                        .reversed())
                .thenComparing(row -> value(row, "id")));
        int offset = WebJson.integer(parameters, "offset", 0, 0, 10000),
            limit = WebJson.integer(parameters, "limit", 100, 1, 200);
        JsonArray list = new JsonArray();
        for (int i = offset; i < Math.min(rows.size(), offset + limit); i++) list.add(rows.get(i));
        JsonObject result = new JsonObject();
        result.add("tasks", list);
        result.add("cpus", AeWebServer.cpuRows(tile));
        result.addProperty("total", rows.size());
        return result;
    }

    private static boolean terminal(String status) {
        return status.equals("completed") || status.equals("cancelled") || status.equals("failed");
    }

    static boolean taskMatches(String status, String filter) {
        return filter.equals("active") ? !terminal(status) : filter.equals("completed") ? terminal(status) : true;
    }

    static boolean materialMatches(JsonObject material, String filter) {
        if (filter.equals("pending")) return material.get("pending")
            .getAsLong() > 0;
        if (filter.equals("active")) return material.get("active")
            .getAsLong() > 0;
        if (filter.equals("completed")) return !material.get("unfinished")
            .getAsBoolean();
        return true;
    }

    private static boolean headerMatches(JsonObject row, String query) {
        JsonObject output = row.has("output") ? row.getAsJsonObject("output") : new JsonObject();
        return WebSearch.matches(
            WebCatalog.searchText(
                output) + " " + value(row, "cpuName") + " " + value(row, "player") + " " + value(row, "id"),
            query);
    }

    private static JsonObject presented(JsonObject item) {
        JsonObject current = copy(item);
        if (current.has("presentationKey")) WebPresentation.decorate(value(current, "presentationKey"), current);
        return current;
    }

    private static JsonArray materials(CraftingCPUCluster cpu, String query) {
        IItemList<IAEStack<?>> list = AEApi.instance()
            .storage()
            .createAEStackList();
        cpu.getModernListOfItem(list, CraftingItemList.ALL);
        List<JsonObject> rows = new ArrayList<>();
        for (IAEStack<?> stack : list) {
            JsonObject row = AeWebServer.describe(stack, 0);
            if (!WebCatalog.matches(row, query)) continue;
            long pending = cpu.getStackAmount(stack, CraftingItemList.PENDING),
                active = cpu.getStackAmount(stack, CraftingItemList.ACTIVE),
                stored = cpu.getStackAmount(stack, CraftingItemList.STORAGE);
            row.addProperty("pending", Long.toString(pending));
            row.addProperty("active", Long.toString(active));
            row.addProperty("stored", Long.toString(stored));
            row.addProperty("unfinished", pending > 0 || active > 0);
            rows.add(row);
        }
        rows.sort(
            Comparator.comparingInt(
                (JsonObject r) -> r.get("unfinished")
                    .getAsBoolean() ? 0 : 1)
                .thenComparing(r -> value(r, "name")));
        JsonArray result = new JsonArray();
        for (int i = 0; i < Math.min(512, rows.size()); i++) result.add(rows.get(i));
        return result;
    }
}
