package dev.gtnh.portprobe.api.web;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.webaccount.PresentationData;

/** Generic, player-associated presentation cache and demand queue. No AE or client rendering dependencies. */
public final class WebPresentation implements AutoCloseable {

    private static volatile WebPresentation active;
    private static final ThreadLocal<UUID> viewer = new ThreadLocal<>();
    private final ThreadPoolExecutor io;
    private volatile PresentationCache cache;
    private final Map<UUID, Provider> providers = new HashMap<>();
    private final Map<UUID, Map<String, Long>> access = new HashMap<>();
    private final Map<UUID, Map<String, Long>> imageAccess = new HashMap<>();
    private final Map<String, Demand> demands = new LinkedHashMap<>();
    private long trafficTime;
    private int traffic;
    private long demandSequence;
    private boolean closed;

    private WebPresentation(Path world) {
        io = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), runnable -> {
            Thread thread = new Thread(runnable, "SinglePortPresentationIO");
            thread.setDaemon(true);
            return thread;
        });
        io.execute(() -> {
            try {
                cache = new PresentationCache(world, 134217728);
                dev.gtnh.portprobe.ProbeSettings.LOG.info("Player-provided item cache ready; uploads are opt-in");
            } catch (Exception failure) {
                dev.gtnh.portprobe.ProbeSettings.LOG.error(
                    "Player item cache could not start; default names and placeholders remain available",
                    failure);
            }
        });
    }

    public static void start(Path world) {
        if (active != null) active.close();
        active = new WebPresentation(world);
    }

    public static boolean available() {
        return active != null;
    }

    public static void enter(UUID player) {
        viewer.set(player);
    }

    public static void leave() {
        viewer.remove();
    }

    public static JsonObject decorate(String key, JsonObject item) {
        item.addProperty("presentationKey", key);
        if (active != null && viewer.get() != null) active.overlay(viewer.get(), key, item);
        return item;
    }

    private synchronized void overlay(UUID player, String key, JsonObject item) {
        if (cache == null) return;
        PresentationCache.Entry entry = selected(player, key);
        if (entry == null) return;
        item.addProperty("name", entry.data.name);
        item.add(
            "description",
            entry.data.json()
                .get("description"));
        item.addProperty("icon", "/api/v1/icons/" + entry.image);
        item.addProperty("presentationRevision", entry.image + "-" + entry.data.textHash);
        // These are server catalog fields, not request strings: item metadata is a JSON number.
        String registry = item.has("registry") ? item.get("registry")
            .getAsString() : "";
        String metadata = item.has("meta") ? item.get("meta")
            .getAsString() : "";
        item.addProperty("search", entry.data.name + " " + registry + " " + metadata);
        Map<String, Long> images = imageAccess.computeIfAbsent(player, ignored -> new LinkedHashMap<>());
        if (images.size() >= 8192 && !images.containsKey(entry.image)) images.remove(
            images.keySet()
                .iterator()
                .next());
        images.put(entry.image, System.currentTimeMillis() + 120000);
    }

    private PresentationCache.Entry selected(UUID player, String key) {
        PresentationCache.Entry own = cache.enabled(player) ? cache.own(player, key) : null;
        return own == null ? cache.shared(key, player) : own;
    }

    /** Record only entries actually returned by an authorized device/recipe request. */
    public static void authorize(UUID player, JsonElement result) {
        WebPresentation service = active;
        if (service != null) service.visit(player, result);
    }

    private synchronized void visit(UUID player, JsonElement value) {
        if (value == null) return;
        if (value.isJsonArray()) {
            for (JsonElement child : value.getAsJsonArray()) visit(player, child);
        } else if (value.isJsonObject()) {
            JsonObject object = value.getAsJsonObject();
            if (object.has("presentationKey")) {
                String key = object.get("presentationKey")
                    .getAsString();
                Map<String, Long> keys = access.computeIfAbsent(player, ignored -> new LinkedHashMap<>());
                if (keys.size() >= 8192 && !keys.containsKey(key)) keys.remove(
                    keys.keySet()
                        .iterator()
                        .next());
                keys.put(key, System.currentTimeMillis() + 120000);
            }
            for (Map.Entry<String, JsonElement> child : object.entrySet()) visit(player, child.getValue());
        }
    }

    public static JsonObject request(UUID player, JsonObject input) {
        WebPresentation service = active;
        if (service == null) throw new WebFailure(503, "presentation_unavailable");
        return service.lookup(player, input);
    }

    private synchronized JsonObject lookup(UUID player, JsonObject input) {
        JsonArray keys = input.getAsJsonArray("keys");
        if (keys == null || keys.size() > 64) throw new WebFailure(400, "invalid_request");
        JsonArray rows = new JsonArray();
        long now = System.currentTimeMillis();
        demands.entrySet()
            .removeIf(entry -> entry.getValue().expires < now);
        access.values()
            .forEach(
                entries -> entries.values()
                    .removeIf(expires -> expires < now));
        access.values()
            .removeIf(Map::isEmpty);
        imageAccess.values()
            .forEach(
                entries -> entries.values()
                    .removeIf(expires -> expires < now));
        imageAccess.values()
            .removeIf(Map::isEmpty);
        for (JsonElement value : keys) {
            String key = value.getAsString();
            if (!PresentationData.validHash(key) || !allowed(player, key, now)) continue;
            JsonObject item = WebCatalog.presentationDefault(key);
            overlay(player, key, item);
            rows.add(item);
            Demand demand = demands.get(key);
            if (demand == null && demands.size() < 4096) {
                demand = new Demand(key, WebCatalog.presentationPublic(key));
                demands.put(key, demand);
            }
            if (demand != null) {
                demand.expires = now + 15000;
                demand.sequence = ++demandSequence;
                if (demand.users.size() < 256) demand.users.add(player);
                demand.needsShared = demand.users.stream()
                    .anyMatch(user -> cache != null && selected(user, key) == null);
            }
        }
        JsonObject output = new JsonObject();
        output.add("items", rows);
        return output;
    }

    private boolean allowed(UUID player, String key, long now) {
        Map<String, Long> keys = access.get(player);
        return keys != null && keys.getOrDefault(key, 0L) >= now;
    }

    public static CompletableFuture<byte[]> image(UUID player, String hash) {
        WebPresentation service = active;
        CompletableFuture<byte[]> result = new CompletableFuture<>();
        if (service == null) {
            result.completeExceptionally(new WebFailure(404, "icon_unavailable"));
            return result;
        }
        synchronized (service) {
            if (service.cache == null || service.imageAccess.getOrDefault(player, java.util.Collections.emptyMap())
                .getOrDefault(hash, 0L) < System.currentTimeMillis()) {
                result.completeExceptionally(new WebFailure(404, "icon_unavailable"));
                return result;
            }
            service.execute(() -> {
                try {
                    result.complete(service.cache.image(hash));
                } catch (Exception failure) {
                    result.completeExceptionally(failure);
                }
            }, () -> result.completeExceptionally(new WebFailure(503, "web_busy")));
        }
        return result;
    }

    /** Called on the server tick, with UUID and connection taken from the live player handler. */
    public static void gameRequest(UUID player, Object connection, String payload, byte[] bytes,
        Consumer<String> callback) {
        WebPresentation service = active;
        if (service == null) {
            callback.accept("{\"error\":\"presentation_unavailable\"}");
            return;
        }
        service.game(player, connection, payload, bytes, callback);
    }

    private synchronized void game(UUID player, Object connection, String payload, byte[] bytes,
        Consumer<String> callback) {
        try {
            if (cache == null || closed) throw new IllegalArgumentException("presentation_loading");
            JsonObject input = new JsonParser().parse(payload)
                .getAsJsonObject();
            String action = WebJson.text(input, "action", "");
            Provider provider = providers.get(player);
            if (provider == null || provider.connection != connection) {
                provider = new Provider(player, connection, demandSequence);
                providers.put(player, provider);
            }
            final Provider current = provider;
            JsonObject reply = new JsonObject();
            reply.addProperty("enabled", cache.enabled(player));
            if (action.equals("hello")) {
                callback.accept(reply.toString());
                return;
            }
            if (action.equals("toggle")) {
                boolean enabled = input.get("enabled")
                    .getAsBoolean();
                if (provider.writing) throw new IllegalArgumentException("presentation_busy");
                provider.writing = true;
                execute(() -> {
                    try {
                        synchronized (this) {
                            if (closed || providers.get(player) != current) return;
                        }
                        cache.enabled(player, enabled);
                        synchronized (this) {
                            current.writing = false;
                            current.task = null;
                            if (!closed && providers.get(player) == current) {
                                JsonObject result = new JsonObject();
                                result.addProperty("enabled", enabled);
                                callback.accept(result.toString());
                            }
                        }
                    } catch (Exception failure) {
                        synchronized (this) {
                            current.writing = false;
                        }
                        callback.accept("{\"error\":\"presentation_storage_failed\"}");
                    }
                }, () -> {
                    current.writing = false;
                    callback.accept("{\"error\":\"presentation_busy\"}");
                });
                return;
            }
            if (!cache.enabled(player)) throw new IllegalArgumentException("presentation_disabled");
            long now = System.currentTimeMillis();
            if (action.equals("poll")) {
                if (!provider.writing && (provider.task == null || provider.task.expires < now) && activeTasks() < 8) {
                    provider.task = null;
                    for (Demand demand : demands.values()) {
                        if (demand.expires < now || demand.sequence <= provider.connectedSequence
                            || provider.checked.contains(demand.key)) continue;
                        if (!demand.publicItem && !allowed(player, demand.key, now)) continue;
                        boolean personal = demand.users.contains(player);
                        PresentationCache.Entry fallback = cache.shared(demand.key);
                        boolean common = demand.publicItem && (fallback == null || fallback.player.equals(player)
                            || demand.needsShared && !demand.users.contains(player));
                        if (!personal && !common) continue;
                        if (!personal && leased(demand.key, now)) continue;
                        JsonObject descriptor = WebCatalog.presentationTask(demand.key);
                        if (descriptor.toString()
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 6000) {
                            provider.checked.add(demand.key);
                            continue;
                        }
                        provider.task = new Task(demand);
                        descriptor.addProperty("token", provider.task.token);
                        descriptor.addProperty("presentationKey", demand.key);
                        reply.add("task", descriptor);
                        break;
                    }
                }
                callback.accept(reply.toString());
                return;
            }
            Task task = provider.task;
            if (task == null || task.expires < now
                || provider.writing
                || !task.token.equals(WebJson.text(input, "token", "")))
                throw new IllegalArgumentException("presentation_task_expired");
            if (action.equals("fail")) {
                provider.checked.add(task.demand.key);
                provider.task = null;
                reply.addProperty("done", true);
            } else if (action.equals("begin")) {
                task.data = PresentationData.parse(input);
                if (!task.data.textHash.equals(WebJson.text(input, "textHash", "")))
                    throw new IllegalArgumentException("invalid_presentation");
                task.image = WebJson.text(input, "imageHash", "");
                if (!PresentationData.validHash(task.image)) throw new IllegalArgumentException("invalid_presentation");
                int size = WebJson.integer(input, "size", 0, 24, PresentationData.MAX_PNG);
                if (cache.hasImage(task.image)) {
                    commit(provider, task, null, callback);
                    return;
                }
                task.png = new byte[size];
                task.offset = 0;
                reply.addProperty("upload", true);
                reply.addProperty("offset", 0);
            } else if (action.equals("chunk")) {
                if (task.png == null || bytes.length == 0
                    || bytes.length > PresentationData.CHUNK
                    || WebJson.integer(input, "offset", -1, 0, PresentationData.MAX_PNG) != task.offset
                    || task.offset + bytes.length > task.png.length)
                    throw new IllegalArgumentException("invalid_presentation_chunk");
                if (now - trafficTime >= 1000) {
                    trafficTime = now;
                    traffic = 0;
                }
                if (now - provider.trafficTime >= 1000) {
                    provider.trafficTime = now;
                    provider.traffic = 0;
                }
                if (traffic + bytes.length > 131072 || provider.traffic + bytes.length > 32768) {
                    reply.addProperty("retry", true);
                } else {
                    traffic += bytes.length;
                    provider.traffic += bytes.length;
                    System.arraycopy(bytes, 0, task.png, task.offset, bytes.length);
                    task.offset += bytes.length;
                    if (task.offset == task.png.length) {
                        commit(provider, task, task.png, callback);
                        return;
                    }
                    reply.addProperty("offset", task.offset);
                }
            } else throw new IllegalArgumentException("invalid_request");
            callback.accept(reply.toString());
        } catch (Exception failure) {
            JsonObject error = new JsonObject();
            error.addProperty(
                "error",
                failure instanceof IllegalArgumentException ? failure.getMessage() : "invalid_presentation");
            callback.accept(error.toString());
        }
    }

    private boolean leased(String key, long now) {
        for (Provider provider : providers.values())
            if (provider.task != null && provider.task.expires >= now && provider.task.demand.key.equals(key))
                return true;
        return false;
    }

    private int activeTasks() {
        long now = System.currentTimeMillis();
        int count = 0;
        for (Provider provider : providers.values()) if (provider.task != null && provider.task.expires >= now) count++;
        return count;
    }

    private void commit(Provider provider, Task task, byte[] png, Consumer<String> callback) {
        provider.writing = true;
        execute(() -> {
            try {
                synchronized (this) {
                    if (closed || providers.get(provider.player) != provider || provider.task != task) return;
                }
                cache.put(provider.player, task.demand.key, task.image, task.data, png, task.demand.publicItem);
                synchronized (this) {
                    provider.writing = false;
                    if (!closed && providers.get(provider.player) == provider && provider.task == task) {
                        task.demand.needsShared = task.demand.users.stream()
                            .anyMatch(user -> selected(user, task.demand.key) == null);
                        provider.checked.add(task.demand.key);
                        provider.task = null;
                        callback.accept("{\"done\":true}");
                    }
                }
            } catch (Exception failure) {
                synchronized (this) {
                    provider.writing = false;
                    provider.task = null;
                    provider.checked.add(task.demand.key);
                }
                dev.gtnh.portprobe.ProbeSettings.LOG
                    .warn("Player-provided item cache write failed ({})", failure.getMessage());
                callback.accept("{\"error\":\"presentation_storage_failed\"}");
            }
        }, () -> {
            provider.writing = false;
            callback.accept("{\"error\":\"presentation_busy\"}");
        });
    }

    private void execute(Runnable work, Runnable rejected) {
        try {
            io.execute(work);
        } catch (java.util.concurrent.RejectedExecutionException busy) {
            rejected.run();
        }
    }

    public static void disconnect(UUID player, Object connection) {
        WebPresentation service = active;
        if (service == null) return;
        synchronized (service) {
            Provider provider = service.providers.get(player);
            if (provider != null && provider.connection == connection) service.providers.remove(player);
        }
    }

    public static void stop() {
        if (active != null) active.close();
    }

    @Override
    public void close() {
        synchronized (this) {
            closed = true;
            providers.clear();
            access.clear();
            imageAccess.clear();
            demands.clear();
            if (active == this) active = null;
        }
        io.shutdown();
    }

    private static final class Provider {

        final UUID player;
        final Object connection;
        final long connectedSequence;
        final Set<String> checked = new HashSet<>();
        Task task;
        boolean writing;
        long trafficTime;
        int traffic;

        Provider(UUID player, Object connection, long connectedSequence) {
            this.player = player;
            this.connection = connection;
            this.connectedSequence = connectedSequence;
        }
    }

    private static final class Demand {

        final String key;
        final boolean publicItem;
        final Set<UUID> users = new HashSet<>();
        long expires;
        long sequence;
        boolean needsShared;

        Demand(String key, boolean publicItem) {
            this.key = key;
            this.publicItem = publicItem;
        }
    }

    private static final class Task {

        final Demand demand;
        final String token = UUID.randomUUID()
            .toString();
        final long expires = System.currentTimeMillis() + 120000;
        PresentationData data;
        String image;
        byte[] png;
        int offset;

        Task(Demand demand) {
            this.demand = demand;
        }
    }
}
