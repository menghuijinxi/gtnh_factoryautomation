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
    private final ThreadPoolExecutor imageIo;
    private final Map<String, CompletableFuture<byte[]>> imageReads = new HashMap<>();
    private volatile PresentationCache cache;
    private final Map<UUID, Provider> providers = new HashMap<>();
    private final Map<UUID, Map<String, Long>> access = new HashMap<>();
    private final Map<UUID, Map<String, Long>> imageAccess = new HashMap<>();
    private final Map<String, Demand> demands = new LinkedHashMap<>();
    private long trafficTime;
    private int traffic;
    private long demandSequence;
    private boolean closed;
    private final String changeEpoch = UUID.randomUUID()
        .toString();
    private long presentationVersion;
    private final java.util.ArrayDeque<PresentationChange> presentationChanges = new java.util.ArrayDeque<>();

    public static final class Updates {

        public final String epoch;
        public final long version;
        public final boolean reset, more;
        public final java.util.List<String> keys;

        Updates(String epoch, long version, boolean reset, boolean more, java.util.List<String> keys) {
            this.epoch = epoch;
            this.version = version;
            this.reset = reset;
            this.more = more;
            this.keys = keys;
        }
    }

    private static final class PresentationChange {

        final long version;
        final String key;

        PresentationChange(long version, String key) {
            this.version = version;
            this.key = key;
        }
    }

    private void changed(String key) {
        presentationChanges.add(new PresentationChange(++presentationVersion, key));
        while (presentationChanges.size() > 32768) presentationChanges.remove();
    }

    /** Internal notification cursor only. Callers still authorize the network and decorate each returned row. */
    public static Updates updates(String epoch, long since) {
        return updates(epoch, since, Long.MAX_VALUE);
    }

    public static Updates updates(String epoch, long since, long through) {
        WebPresentation service = active;
        if (service == null) return new Updates("", 0, !epoch.isEmpty(), false, java.util.Collections.emptyList());
        synchronized (service) {
            boolean reset = !epoch.isEmpty() && (!service.changeEpoch.equals(epoch) || since < 0
                || since > service.presentationVersion
                || !service.presentationChanges.isEmpty() && since < service.presentationChanges.peek().version - 1);
            if (epoch.isEmpty() || reset) return new Updates(
                service.changeEpoch,
                service.presentationVersion,
                reset,
                false,
                java.util.Collections.emptyList());
            long target = Math.max(since, Math.min(through, service.presentationVersion));
            if (since == target)
                return new Updates(service.changeEpoch, since, false, false, java.util.Collections.emptyList());
            java.util.Set<String> keys = new java.util.LinkedHashSet<>();
            long next = since;
            int count = 0;
            for (PresentationChange change : service.presentationChanges) {
                if (change.version <= since) continue;
                if (change.version > target) break;
                if (change.key == null) return new Updates(
                    service.changeEpoch,
                    service.presentationVersion,
                    true,
                    false,
                    java.util.Collections.emptyList());
                keys.add(change.key);
                next = change.version;
                if (++count >= 128) break;
            }
            return new Updates(service.changeEpoch, next, false, next < target, new java.util.ArrayList<>(keys));
        }
    }

    private WebPresentation(Path game) {
        imageIo = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(256), runnable -> {
            Thread thread = new Thread(runnable, "SinglePortPresentationImages");
            thread.setDaemon(true);
            return thread;
        });
        io = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), runnable -> {
            Thread thread = new Thread(runnable, "SinglePortPresentationIO");
            thread.setDaemon(true);
            return thread;
        });
        io.execute(() -> {
            try {
                PresentationCache loaded = new PresentationCache(
                    game,
                    dev.gtnh.portprobe.ProbeSettings.presentationImageCacheMiB * 1048576L);
                synchronized (this) {
                    cache = loaded;
                    changed(null);
                }
                dev.gtnh.portprobe.ProbeSettings.LOG.info(
                    "Player-provided item cache ready at {}; PNG budget={} MiB with automatic reclamation; uploads are opt-in",
                    game.resolve("cache/singleport-presentations")
                        .toAbsolutePath(),
                    dev.gtnh.portprobe.ProbeSettings.presentationImageCacheMiB);
            } catch (Exception failure) {
                dev.gtnh.portprobe.ProbeSettings.LOG.error(
                    "Player item cache could not start; default names and placeholders remain available",
                    failure);
            }
        });
    }

    /** The root is the server game directory, not a world/save directory. */
    public static void start(Path game) {
        if (active != null) active.close();
        active = new WebPresentation(game);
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
        PresentationCache.Entry image = selectedImage(player, key);
        item.addProperty("icon", image == null ? "" : "/api/v1/icons/" + image.image);
        item.addProperty("presentationRevision", (image == null ? "" : image.image) + "-" + entry.data.textHash);
        if (!entry.data.groupId.isEmpty()) {
            JsonObject group = new JsonObject();
            group.addProperty("id", entry.data.groupId);
            group.addProperty("name", entry.data.groupName);
            item.add("catalogGroup", group);
        }
        // These are server catalog fields, not request strings: item metadata is a JSON number.
        String registry = item.has("registry") ? item.get("registry")
            .getAsString() : "";
        String metadata = item.has("meta") ? item.get("meta")
            .getAsString() : "";
        item.addProperty("search", entry.data.name + " " + registry + " " + metadata);
    }

    private PresentationCache.Entry selected(UUID player, String key) {
        PresentationCache.Entry own = cache.enabled(player) ? cache.own(player, key) : null;
        return own == null ? cache.shared(key, player) : own;
    }

    private PresentationCache.Entry selectedImage(UUID player, String key) {
        PresentationCache.Entry own = cache.enabled(player) ? cache.own(player, key) : null;
        return own != null && !own.image.isEmpty() ? own : cache.sharedImage(key, player);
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
                // Grant PNG access only for returned rows. Catalog filtering may describe tens of thousands
                // of invisible items and must not evict the images of the page the user actually sees.
                if (object.has("icon")) {
                    String icon = object.get("icon")
                        .getAsString();
                    if (icon.matches("/api/v1/icons/[a-f0-9]{64}")) {
                        Map<String, Long> images = imageAccess
                            .computeIfAbsent(player, ignored -> new LinkedHashMap<>());
                        String hash = icon.substring("/api/v1/icons/".length());
                        if (cache != null) cache.usedImage(hash);
                        if (images.size() >= 8192 && !images.containsKey(hash)) images.remove(
                            images.keySet()
                                .iterator()
                                .next());
                        images.put(hash, System.currentTimeMillis() + 120000);
                    }
                }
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
            visit(player, item);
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
                    .anyMatch(user -> cache != null && selectedImage(user, key) == null);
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
            CompletableFuture<byte[]> existing = service.imageReads.get(hash);
            if (existing != null) return existing;
            service.imageReads.put(hash, result);
            try {
                service.imageIo.execute(() -> {
                    try {
                        result.complete(service.cache.image(hash));
                    } catch (Exception failure) {
                        result.completeExceptionally(failure);
                    } finally {
                        synchronized (service) {
                            service.imageReads.remove(hash, result);
                        }
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException busy) {
                service.imageReads.remove(hash, result);
                result.completeExceptionally(new WebFailure(503, "web_busy"));
            }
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
            Provider root = provider;
            int lane = WebJson.integer(input, "lane", 0, 0, 2);
            if (lane != 0) {
                if (!root.pipeline) throw new IllegalArgumentException("invalid_request");
                provider = root.lanes.computeIfAbsent(lane, n -> new Provider(root));
            }
            final Provider current = provider;
            if (action.equals("hello")) {
                provider.textSync = input.has("textSync") && input.get("textSync")
                    .getAsBoolean();
                provider.recipeCategories = input.has("recipeCategories") && input.get("recipeCategories")
                    .getAsBoolean();
                provider.aeResources = WebJson.bool(input, "aeResources", false);
                provider.pipeline = WebJson.bool(input, "pipeline", false);
            }
            JsonObject reply = new JsonObject();
            reply.addProperty("enabled", cache.enabled(player));
            reply.addProperty("textSync", true);
            if (root.pipeline) reply.addProperty("pipeline", 3);
            if (action.equals("hello")) {
                callback.accept(reply.toString());
                return;
            }
            if (action.equals("toggle")) {
                boolean enabled = input.get("enabled")
                    .getAsBoolean();
                if (root.lanes.values()
                    .stream()
                    .anyMatch(value -> value.writing)) throw new IllegalArgumentException("presentation_busy");
                provider.writing = true;
                execute(() -> {
                    try {
                        synchronized (this) {
                            if (closed || !connected(current)) return;
                        }
                        cache.enabled(player, enabled);
                        synchronized (this) {
                            current.writing = false;
                            changed(null);
                            for (Provider value : root.lanes.values()) value.task = null;
                            current.task = null;
                            current.textTask = null;
                            current.textCursor = 0;
                            current.fluidTextCursor = 0;
                            if (!closed && connected(current)) {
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
            if (action.equals("texts")) {
                receiveTexts(provider, input, bytes, callback);
                return;
            }
            if (action.equals("poll")) {
                assign(provider, reply, now);
                callback.accept(reply.toString());
                return;
            }
            Task task = provider.task;
            if (task == null || task.expires < now
                || provider.writing
                || !task.token.equals(WebJson.text(input, "token", "")))
                throw new IllegalArgumentException("presentation_task_expired");
            if (!task.demand.publicItem && !allowed(player, task.demand.key, now))
                throw new IllegalArgumentException("presentation_task_expired");
            if (action.equals("fail")) {
                failed(provider, task.demand.key);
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
                if (provider.pipeline && bytes.length > 0) {
                    JsonObject chunk = new JsonObject();
                    chunk.addProperty("action", "chunk");
                    chunk.addProperty("token", task.token);
                    chunk.addProperty("offset", 0);
                    chunk.addProperty("lane", lane);
                    game(player, connection, chunk.toString(), bytes, callback);
                    return;
                }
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
                if (now - root.trafficTime >= 1000) {
                    root.trafficTime = now;
                    root.traffic = 0;
                }
                if (traffic + bytes.length > 131072 || root.traffic + bytes.length > 32768) {
                    reply.addProperty("retry", true);
                    reply.addProperty(
                        "retryAfterMs",
                        Math.max(
                            1,
                            Math.max(
                                traffic + bytes.length > 131072 ? trafficTime + 1000 - now : 0,
                                root.traffic + bytes.length > 32768 ? root.trafficTime + 1000 - now : 0)));
                } else {
                    traffic += bytes.length;
                    root.traffic += bytes.length;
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
            if ("presentation_busy".equals(WebJson.text(error, "error", ""))) error.addProperty("retryAfterMs", 50);
            callback.accept(error.toString());
        }
    }

    private void assign(Provider provider, JsonObject reply, long now) {
        UUID player = provider.player;
        if (!provider.writing && provider.task != null
            && !provider.task.demand.publicItem
            && !allowed(player, provider.task.demand.key, now)) provider.task = null;
        if (!provider.writing && provider.task == null
            && provider.imagesSinceText >= 4
            && textBatch(provider, reply, now)) {
            provider.imagesSinceText = 0;
            return;
        }
        if (!provider.writing && (provider.task == null || provider.task.expires < now) && activeTasks() < 8) {
            provider.task = null;
            for (Demand demand : demands.values()) {
                if (WebCatalog.isRecipeCategory(demand.key) && !provider.recipeCategories) continue;
                if (WebCatalog.isResource(demand.key) && !provider.aeResources) continue;
                if (demand.expires < now || demand.sequence <= provider.connectedSequence) continue;
                if (provider.checked.contains(demand.key) && (!provider.confirmedImages.containsKey(demand.key)
                    || cache.hasImage(provider.confirmedImages.get(demand.key)))) continue;
                if (leasedBy(provider.root, demand.key, now)) continue;
                if (provider.retryAfter.getOrDefault(demand.key, 0L) > now) continue;
                if (!demand.publicItem && !allowed(player, demand.key, now)) continue;
                boolean personal = demand.users.contains(player);
                PresentationCache.Entry fallback = cache.sharedImage(demand.key, null);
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
                provider.imagesSinceText++;
                break;
            }
        }
        // A client may time out or lose local work while this lease is still live. Re-send it
        // on poll so it can restart begin/chunk, rather than silently withholding work for 120s.
        if (!reply.has("task") && !provider.writing && provider.task != null && provider.task.expires >= now) {
            JsonObject descriptor = WebCatalog.presentationTask(provider.task.demand.key);
            descriptor.addProperty("token", provider.task.token);
            descriptor.addProperty("presentationKey", provider.task.demand.key);
            reply.add("task", descriptor);
        }
        if (!reply.has("task") && !provider.writing && provider.task == null) textBatch(provider, reply, now);
    }

    private boolean connected(Provider provider) {
        return providers.get(provider.player) == provider.root && !closed;
    }

    private boolean leasedBy(Provider root, String key, long now) {
        for (Provider lane : root.lanes.values()) {
            Task task = lane.task;
            if (task != null && task.expires >= now
                && (task.demand.key.equals(key) || task.next != null && task.next.demand.key.equals(key))) return true;
        }
        return false;
    }

    private boolean leased(String key, long now) {
        for (Provider root : providers.values())
            for (Provider provider : root.lanes.values()) if (provider.task != null && provider.task.expires >= now
                && (provider.task.demand.key.equals(key)
                    || provider.task.next != null && provider.task.next.demand.key.equals(key)))
                return true;
        return false;
    }

    private void failed(Provider provider, String key) {
        int failures = provider.failures.merge(key, 1, Integer::sum);
        if (failures >= 3) {
            provider.checked.add(key);
            provider.confirmedImages.remove(key);
        } else provider.retryAfter.put(key, System.currentTimeMillis() + failures * 5000L);
    }

    private int activeTasks() {
        long now = System.currentTimeMillis();
        int count = 0;
        for (Provider root : providers.values()) for (Provider provider : root.lanes.values())
            if (provider.task != null && provider.task.expires >= now) count += provider.task.next == null ? 1 : 2;
        return count;
    }

    private void commit(Provider provider, Task task, byte[] png, Consumer<String> callback) {
        JsonObject completion = new JsonObject();
        completion.addProperty("done", true);
        if (provider.pipeline && activeTasks() < 7) {
            provider.task = null;
            boolean checked = provider.checked.add(task.demand.key);
            assign(provider, completion, System.currentTimeMillis());
            task.next = provider.task;
            provider.task = task;
            if (checked) provider.checked.remove(task.demand.key);
        }
        provider.writing = true;
        execute(() -> {
            long started = System.nanoTime();
            try {
                synchronized (this) {
                    if (closed || !connected(provider) || provider.task != task) return;
                }
                cache.put(provider.player, task.demand.key, task.image, task.data, png, task.demand.publicItem);
                synchronized (this) {
                    provider.writing = false;
                    if (connected(provider) && provider.task == task) {
                        task.demand.needsShared = task.demand.users.stream()
                            .anyMatch(user -> selectedImage(user, task.demand.key) == null);
                        changed(task.demand.key);
                        provider.checked.add(task.demand.key);
                        provider.confirmedImages.put(task.demand.key, task.image);
                        provider.failures.remove(task.demand.key);
                        provider.retryAfter.remove(task.demand.key);
                        provider.task = task.next;
                        dev.gtnh.webaccount.WebPerformance.record("image.commit", System.nanoTime() - started);
                        callback.accept(completion.toString());
                    }
                }
            } catch (Exception failure) {
                synchronized (this) {
                    provider.writing = false;
                    provider.task = null;
                    failed(provider, task.demand.key);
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

    private boolean textBatch(Provider provider, JsonObject reply, long now) {
        if (!provider.textSync) return false;
        if (provider.textTask != null && provider.textTask.expires < now) {
            provider.textCursor = provider.textTask.start;
            provider.fluidTextCursor = provider.textTask.fluidStart;
            provider.textTask = null;
        }
        if (provider.textTask != null) {
            JsonArray pending = new JsonArray();
            for (String key : provider.textTask.keys) {
                JsonObject descriptor = WebCatalog.presentationTask(key);
                descriptor.addProperty("presentationKey", key);
                pending.add(descriptor);
            }
            reply.add("texts", pending);
            reply.addProperty("textToken", provider.textTask.token);
            return true;
        }
        TextTask batch = new TextTask(provider.textCursor, provider.fluidTextCursor);
        JsonArray descriptors = new JsonArray();
        int size = 0, inspected = 0;
        while ((provider.textCursor < WebCatalog.presentationCount()
            || provider.fluidTextCursor < WebCatalog.fluidPresentationCount()) && descriptors.size() < 8
            && inspected++ < 64) {
            // Reserve half a batch for fluids so a large item catalog cannot delay every gas name.
            boolean fluid = provider.fluidTextCursor < WebCatalog.fluidPresentationCount()
                && (descriptors.size() < 4 || provider.textCursor >= WebCatalog.presentationCount());
            String key = fluid ? WebCatalog.fluidPresentationKeyAt(provider.fluidTextCursor++)
                : WebCatalog.presentationKeyAt(provider.textCursor++);
            if (!fluid && WebCatalog.isFluid(key)) continue;
            if (WebCatalog.isRecipeCategory(key) && !provider.recipeCategories) continue;
            if (WebCatalog.isResource(key) && !provider.aeResources) continue;
            if (!WebCatalog.presentationPublic(key) && !allowed(provider.player, key, now)) continue;
            JsonObject descriptor = WebCatalog.presentationTask(key);
            descriptor.addProperty("presentationKey", key);
            int length = descriptor.toString()
                .getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            if (length > 6000) continue;
            if (size + length > 7000) {
                if (fluid) provider.fluidTextCursor--;
                else provider.textCursor--;
                break;
            }
            size += length;
            batch.keys.add(key);
            descriptors.add(descriptor);
        }
        if (descriptors.size() == 0) return false;
        provider.textTask = batch;
        reply.add("texts", descriptors);
        reply.addProperty("textToken", batch.token);
        return true;
    }

    private void receiveTexts(Provider provider, JsonObject input, byte[] bytes, Consumer<String> callback) {
        TextTask task = provider.textTask;
        if (provider.writing || task == null
            || task.expires < System.currentTimeMillis()
            || !task.token.equals(WebJson.text(input, "token", "")))
            throw new IllegalArgumentException("presentation_task_expired");
        if (bytes.length == 0 || bytes.length > PresentationData.CHUNK)
            throw new IllegalArgumentException("invalid_presentation");
        long now = System.currentTimeMillis();
        if (now - provider.textTrafficTime >= 1000) {
            provider.textTrafficTime = now;
            provider.textTraffic = 0;
        }
        if (provider.textTraffic + bytes.length > 65536) {
            callback
                .accept("{\"retry\":true,\"retryAfterMs\":" + Math.max(1, provider.textTrafficTime + 1000 - now) + "}");
            return;
        }
        provider.textTraffic += bytes.length;
        JsonArray rows = new JsonParser().parse(new String(bytes, java.nio.charset.StandardCharsets.UTF_8))
            .getAsJsonArray();
        if (rows.size() == 0 || rows.size() > 32) throw new IllegalArgumentException("invalid_presentation");
        java.util.List<PresentationCache.Text> texts = new java.util.ArrayList<>();
        Set<String> completed = new HashSet<>();
        for (JsonElement value : rows) {
            JsonObject row = value.getAsJsonObject();
            String key = WebJson.text(row, "presentationKey", "");
            if (!task.keys.contains(key) || !completed.add(key))
                throw new IllegalArgumentException("invalid_presentation");
            boolean publicItem = WebCatalog.presentationPublic(key);
            if (!publicItem && !allowed(provider.player, key, System.currentTimeMillis()))
                throw new IllegalArgumentException("presentation_task_expired");
            if (row.has("missing") && row.get("missing")
                .getAsBoolean()) continue;
            PresentationData data = PresentationData.parse(row);
            if (!data.textHash.equals(WebJson.text(row, "textHash", "")))
                throw new IllegalArgumentException("invalid_presentation");
            texts.add(new PresentationCache.Text(key, data, publicItem));
        }
        provider.writing = true;
        execute(() -> {
            try {
                synchronized (this) {
                    if (closed || !connected(provider) || provider.textTask != task) return;
                }
                cache.putTexts(provider.player, texts);
                synchronized (this) {
                    provider.writing = false;
                    if (closed || !connected(provider) || provider.textTask != task) return;
                    for (PresentationCache.Text text : texts) changed(text.key);
                    task.keys.removeAll(completed);
                    boolean done = task.keys.isEmpty();
                    if (done) provider.textTask = null;
                    callback.accept("{\"textsDone\":" + done + "}");
                }
            } catch (Exception failure) {
                synchronized (this) {
                    provider.writing = false;
                }
                callback.accept("{\"error\":\"presentation_storage_failed\"}");
            }
        }, () -> {
            provider.writing = false;
            callback.accept("{\"error\":\"presentation_busy\"}");
        });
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
        imageIo.shutdown();
    }

    private static final class Provider {

        final UUID player;
        final Object connection;
        final long connectedSequence;
        final Provider root;
        final Map<Integer, Provider> lanes;
        final Set<String> checked;
        final Map<String, String> confirmedImages;
        final Map<String, Integer> failures;
        final Map<String, Long> retryAfter;
        Task task;
        TextTask textTask;
        int textCursor;
        int fluidTextCursor;
        long textTrafficTime;
        int textTraffic;
        int imagesSinceText;
        boolean pipeline;
        boolean textSync;
        boolean recipeCategories;
        boolean aeResources;
        boolean writing;
        long trafficTime;
        int traffic;

        Provider(UUID player, Object connection, long connectedSequence) {
            this.player = player;
            this.connection = connection;
            this.connectedSequence = connectedSequence;
            this.root = this;
            this.lanes = new LinkedHashMap<>();
            this.lanes.put(0, this);
            this.checked = new HashSet<>();
            this.confirmedImages = new HashMap<>();
            this.failures = new HashMap<>();
            this.retryAfter = new HashMap<>();
        }

        Provider(Provider root) {
            this.root = root;
            this.lanes = root.lanes;
            this.player = root.player;
            this.connection = root.connection;
            this.connectedSequence = root.connectedSequence;
            this.checked = root.checked;
            this.confirmedImages = root.confirmedImages;
            this.failures = root.failures;
            this.retryAfter = root.retryAfter;
            this.pipeline = true;
            this.recipeCategories = root.recipeCategories;
            this.aeResources = root.aeResources;
        }
    }

    private static final class TextTask {

        final String token = UUID.randomUUID()
            .toString();
        final long expires = System.currentTimeMillis() + 120000;
        final int start;
        final int fluidStart;
        final Set<String> keys = new HashSet<>();

        TextTask(int start, int fluidStart) {
            this.start = start;
            this.fluidStart = fluidStart;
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
        Task next;
        PresentationData data;
        String image;
        byte[] png;
        int offset;

        Task(Demand demand) {
            this.demand = demand;
        }
    }
}
