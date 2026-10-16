package dev.gtnh.portprobe.api.web;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** General device registration, access policy and bounded scheduling live in the existing server-only mod. */
public final class WebPlatform {

    public interface TeamProvider {

        String team(UUID player);

        boolean member(String team, UUID player);
    }

    private static final Map<String, WebDeviceProvider> providers = new LinkedHashMap<>();
    private static final ArrayBlockingQueue<Call> queue = new ArrayBlockingQueue<>(128);
    private static final Map<UUID, Integer> pending = new ConcurrentHashMap<>();
    private static volatile TeamProvider teams;
    private static boolean attached;
    private static long nextMetrics;

    private WebPlatform() {}

    public static synchronized void register(WebDeviceProvider provider) {
        if (!provider.type()
            .matches("[a-z0-9_.:-]{1,80}") || providers.containsKey(provider.type()))
            throw new IllegalArgumentException("duplicate_device_type");
        providers.put(provider.type(), provider);
    }

    public static void registerTeams(TeamProvider provider) {
        teams = provider;
    }

    public static String team(UUID player) {
        return teams == null ? "" : teams.team(player);
    }

    public static boolean teamAccess(UUID owner, String team, UUID viewer) {
        if (owner == null) return false;
        if (team == null || team.isEmpty()) return owner.equals(viewer);
        return teams != null && teams.member(team, viewer);
    }

    public static synchronized void attach() {
        if (!attached) {
            FMLCommonHandler.instance()
                .bus()
                .register(new WebPlatform());
            attached = true;
        }
    }

    public static CompletableFuture<JsonObject> request(WebUser user, String path, JsonObject input, boolean action,
        BooleanSupplier valid) {
        Call call = new Call(user, path, input, action, valid);
        synchronized (pending) {
            int count = pending.getOrDefault(user.uuid, 0);
            if (count >= 2 || !queue.offer(call)) {
                call.result.completeExceptionally(new IllegalArgumentException("web_busy"));
                return call.result;
            }
            pending.put(user.uuid, count + 1);
        }
        return call.result;
    }

    public static void clear() {
        for (Call call; (call = queue.poll()) != null;)
            call.result.completeExceptionally(new IllegalArgumentException("device_unavailable"));
        pending.clear();
        WebCatalog.clear();
        WebPlayers.clear();
        WebRecipes.clear();
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            WebRecipes.tick();
            pump();
        }
    }

    public static void pump() {
        if (System.currentTimeMillis() >= nextMetrics) {
            nextMetrics = System.currentTimeMillis() + 60000;
            String metrics = dev.gtnh.webaccount.WebPerformance.summary();
            if (!metrics.isEmpty())
                dev.gtnh.portprobe.ProbeSettings.LOG.info("Web performance count/total/max: {}", metrics);
        }
        long end = System.nanoTime() + 6000000;
        for (int i = 0; i < 8 && System.nanoTime() < end; i++) {
            Call call = queue.poll();
            if (call == null) break;
            long started = System.nanoTime();
            dev.gtnh.webaccount.WebPerformance.record("web.queue", started - call.created);
            try {
                if (call.expires <= System.currentTimeMillis() || !call.valid.getAsBoolean())
                    throw new IllegalArgumentException("request_expired");
                WebPresentation.enter(call.user.uuid);
                JsonObject result;
                try {
                    result = dispatch(call);
                    WebPresentation.authorize(call.user.uuid, result);
                } finally {
                    WebPresentation.leave();
                }
                call.result.complete(result);
            } catch (Exception failure) {
                call.result.completeExceptionally(failure);
            } catch (LinkageError unavailable) {
                dev.gtnh.portprobe.ProbeSettings.LOG.warn(
                    "Web request {} could not resolve a server-side class; this request was isolated",
                    call.path,
                    unavailable);
                call.result.completeExceptionally(new WebFailure(503, "web_provider_unavailable"));
            } finally {
                dev.gtnh.webaccount.WebPerformance.record("web.dispatch", System.nanoTime() - started);
                synchronized (pending) {
                    pending.computeIfPresent(call.user.uuid, (id, n) -> n <= 1 ? null : n - 1);
                }
            }
        }
    }

    private static synchronized JsonObject dispatch(Call call) throws Exception {
        JsonObject result = new JsonObject();
        if (call.path.equals("/api/v1/catalog/presentations")) {
            if (!call.action) throw new WebFailure(405, "method_not_allowed");
            return WebPresentation.request(call.user.uuid, call.input);
        }
        if (!call.action && call.path.equals("/api/v1/catalog/items")) return WebCatalog.search(call.input);
        if (!call.action && call.path.equals("/api/v1/catalog/recipes")) return WebRecipes.query(call.input);
        if (call.path.equals("/api/v1/devices/overview")) {
            if (call.action) throw new WebFailure(405, "method_not_allowed");
            String type = WebJson.text(call.input, "type", "");
            WebDeviceProvider provider = providers.get(type);
            if (provider == null) throw new WebFailure(404, "web_provider_unavailable");
            return provider.overview(call.user, call.input);
        }
        if (call.path.equals("/api/v1/devices")) {
            if (call.action) throw new WebFailure(405, "method_not_allowed");
            JsonArray devices = new JsonArray();
            for (WebDeviceProvider provider : providers.values()) for (JsonElement item : provider.devices(call.user)) {
                item.getAsJsonObject()
                    .addProperty("type", provider.type());
                devices.add(item);
                if (devices.size() >= 256) break;
            }
            result.add("devices", devices);
            JsonArray diagnostics = new JsonArray();
            for (WebDeviceProvider provider : providers.values())
                for (JsonElement item : provider.diagnostics(call.user)) {
                    if (diagnostics.size() >= 256) break;
                    item.getAsJsonObject()
                        .addProperty("type", provider.type());
                    diagnostics.add(item);
                }
            result.add("diagnostics", diagnostics);
            return result;
        }
        if (call.path.equals("/api/v1/device-types")) {
            if (call.action) throw new WebFailure(405, "method_not_allowed");
            JsonArray types = new JsonArray();
            for (WebDeviceProvider provider : providers.values()) types.add(provider.schema());
            result.add("types", types);
            return result;
        }
        String[] parts = call.path.split("/");
        if (parts.length != 7 || !parts[4].matches("[a-zA-Z0-9_-]{1,80}")
            || !parts[6].matches("[a-zA-Z0-9_.-]{1,64}")
            || !parts[5].equals(call.action ? "actions" : "views")) throw new IllegalArgumentException("not_found");
        for (WebDeviceProvider provider : providers.values()) for (JsonElement item : provider.devices(call.user)) {
            if (parts[4].equals(
                item.getAsJsonObject()
                    .get("id")
                    .getAsString()))
                return call.action ? provider.action(call.user, parts[4], parts[6], call.input)
                    : provider.view(call.user, parts[4], parts[6], call.input);
        }
        throw new IllegalArgumentException("not_found");
    }

    private static final class Call {

        final WebUser user;
        final String path;
        final JsonObject input;
        final boolean action;
        final BooleanSupplier valid;
        final long created = System.nanoTime();
        final long expires = System.currentTimeMillis() + 10000;
        final CompletableFuture<JsonObject> result = new CompletableFuture<>();

        Call(WebUser user, String path, JsonObject input, boolean action, BooleanSupplier valid) {
            this.user = user;
            this.path = path;
            this.input = input;
            this.action = action;
            this.valid = valid;
        }
    }
}
