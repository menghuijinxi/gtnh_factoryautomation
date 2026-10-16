package dev.gtnh.portprobe.api.web;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.webaccount.PresentationData;

/** Disk work is performed by the presentation IO worker; memory lookups are synchronized. */
public final class PresentationCache {

    public static final class Entry {

        public final UUID player;
        public final String image;
        public final PresentationData data;
        private final boolean publicItem;

        Entry(UUID player, String image, PresentationData data, boolean publicItem) {
            this.player = player;
            this.image = image;
            this.data = data;
            this.publicItem = publicItem;
        }
    }

    private final Path directory;
    private final long capacity;
    private final long compactThreshold;
    private long nextCompaction;
    private long size;
    private final Map<UUID, Boolean> enabled = new HashMap<>();
    private final Map<UUID, Map<String, Entry>> players = new HashMap<>();
    private final Map<String, Entry> shared = new HashMap<>();
    private final Map<String, java.util.LinkedHashMap<UUID, Entry>> sharedSources = new HashMap<>();
    private final Set<String> images = new HashSet<>();
    private final java.util.LinkedHashMap<String, Long> imageSizes = new java.util.LinkedHashMap<>(64, .75F, true);
    private final java.util.LinkedHashMap<String, byte[]> imageMemory = new java.util.LinkedHashMap<>(64, .75F, true);
    private int memoryBytes;

    public static final class Text {

        final String key;
        final PresentationData data;
        final boolean publicItem;

        public Text(String key, PresentationData data, boolean publicItem) {
            this.key = key;
            this.data = data;
            this.publicItem = publicItem;
        }
    }

    public PresentationCache(Path game, long capacity) throws IOException {
        this(game, capacity, 67108864);
    }

    PresentationCache(Path game, long capacity, long compactThreshold) throws IOException {
        this.directory = game.resolve("cache/singleport-presentations");
        this.capacity = capacity;
        this.compactThreshold = compactThreshold;
        this.nextCompaction = compactThreshold;
        Files.createDirectories(directory.resolve("images"));
        try (java.nio.file.DirectoryStream<Path> files = Files
            .newDirectoryStream(directory.resolve("images"), "*.png")) {
            for (Path file : files) {
                String hash = file.getFileName()
                    .toString()
                    .replaceFirst("\\.png$", "");
                if (PresentationData.validHash(hash) && Files.size(file) <= PresentationData.MAX_PNG) {
                    images.add(hash);
                    long bytes = Files.size(file);
                    imageSizes.put(hash, bytes);
                    size += bytes;
                }
            }
        }
        // File timestamps retain approximate recency across restarts; reads update the in-memory order.
        java.util.List<String> ordered = new java.util.ArrayList<>(images);
        Map<String, Long> modified = new HashMap<>();
        for (String hash : ordered) modified.put(
            hash,
            Files.getLastModifiedTime(imagePath(hash))
                .toMillis());
        ordered.sort(java.util.Comparator.comparingLong(modified::get));
        imageSizes.clear();
        for (String hash : ordered) imageSizes.put(hash, Files.size(imagePath(hash)));
        Path journal = directory.resolve("index.jsonl");
        if (Files.exists(journal)) {
            // Ignore an incomplete final record left by a terminated process.
            long complete = 0, position = 0;
            try (java.io.InputStream reader = Files.newInputStream(journal)) {
                java.io.ByteArrayOutputStream line = new java.io.ByteArrayOutputStream();
                byte[] block = new byte[32768];
                for (int count; (count = reader.read(block)) != -1;) {
                    for (int i = 0; i < count; i++) {
                        position++;
                        if (block[i] == '\n') {
                            if (line.size() > 16384) throw new IOException("presentation_index_too_large");
                            try {
                                restore(
                                    new JsonParser().parse(new String(line.toByteArray(), StandardCharsets.UTF_8))
                                        .getAsJsonObject());
                            } catch (RuntimeException invalid) {
                                throw new IOException("presentation_index_invalid", invalid);
                            }
                            line.reset();
                            complete = position;
                        } else if (line.size() <= 16384) line.write(block[i]);
                    }
                }
            }
            if (complete != position) try (java.nio.channels.SeekableByteChannel writer = Files
                .newByteChannel(journal, StandardOpenOption.WRITE)) {
                    writer.truncate(complete);
                }
        }
        if (Files.exists(journal) && Files.size(journal) >= compactThreshold) compact();
        makeRoom(0);
    }

    public synchronized boolean enabled(UUID player) {
        return enabled.getOrDefault(player, false);
    }

    public synchronized Entry own(UUID player, String key) {
        Map<String, Entry> entries = players.get(player);
        return availableImage(entries == null ? null : entries.get(key));
    }

    public synchronized Entry shared(String key) {
        return availableImage(shared.get(key));
    }

    public synchronized Entry shared(String key, UUID excludedPlayer) {
        Entry selected = shared.get(key);
        if (selected == null || !selected.player.equals(excludedPlayer)) return availableImage(selected);
        Map<UUID, Entry> sources = sharedSources.get(key);
        if (sources != null)
            for (Entry entry : sources.values()) if (!entry.player.equals(excludedPlayer)) return availableImage(entry);
        return null;
    }

    public synchronized boolean hasImage(String hash) {
        return images.contains(hash);
    }

    public synchronized void usedImage(String hash) {
        imageSizes.get(hash);
    }

    public synchronized Entry sharedImage(String key, UUID excludedPlayer) {
        Map<UUID, Entry> sources = sharedSources.get(key);
        if (sources != null) for (Entry entry : sources.values())
            if (!entry.player.equals(excludedPlayer) && images.contains(entry.image)) return entry;
        return null;
    }

    private Entry availableImage(Entry entry) {
        return entry == null || entry.image.isEmpty() || images.contains(entry.image) ? entry
            : new Entry(entry.player, "", entry.data, entry.publicItem);
    }

    private Path imagePath(String hash) {
        return directory.resolve("images/" + hash + ".png");
    }

    /** Reclaim PNGs only. Their names/descriptions and provider preferences remain available. */
    private synchronized void makeRoom(long incoming) throws IOException {
        if (incoming > capacity) throw new IOException("presentation_cache_full");
        while (size + incoming > capacity && !imageSizes.isEmpty()) {
            String oldest = imageSizes.keySet()
                .iterator()
                .next();
            Files.deleteIfExists(imagePath(oldest));
            size -= imageSizes.remove(oldest);
            images.remove(oldest);
            byte[] memory = imageMemory.remove(oldest);
            if (memory != null) memoryBytes -= memory.length;
        }
    }

    /** Text is independent of rendering, but updating it must retain the player's previous PNG. */
    public void putTexts(UUID player, java.util.List<Text> rows) throws IOException {
        StringBuilder journal = new StringBuilder();
        java.util.List<JsonObject> records = new java.util.ArrayList<>();
        for (Text row : rows) {
            if (!PresentationData.validHash(row.key)) throw new IOException("invalid_presentation");
            Entry previous = own(player, row.key);
            if (previous != null && previous.data.textHash.equals(row.data.textHash)) continue;
            JsonObject record = row.data.json();
            record.addProperty("player", player.toString());
            record.addProperty("key", row.key);
            record.addProperty("image", previous == null ? "" : previous.image);
            record.addProperty("shared", row.publicItem);
            records.add(record);
            journal.append(record)
                .append('\n');
        }
        if (records.isEmpty()) return;
        append(journal.toString());
        synchronized (this) {
            for (JsonObject record : records) restore(record);
        }
    }

    public void enabled(UUID player, boolean value) throws IOException {
        JsonObject record = new JsonObject();
        record.addProperty("player", player.toString());
        record.addProperty("enabled", value);
        append(record);
        synchronized (this) {
            enabled.put(player, value);
        }
    }

    public Entry put(UUID player, String key, String image, PresentationData data, byte[] png, boolean publicItem)
        throws IOException {
        if (!PresentationData.validHash(key) || !PresentationData.validHash(image))
            throw new IOException("invalid_presentation");
        if (!hasImage(image)) {
            validatePng(png, image);
            makeRoom(png.length);
            Path target = imagePath(image);
            Path temporary = directory.resolve("images/" + image + ".tmp");
            Files.write(temporary, png);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            synchronized (this) {
                images.add(image);
                imageSizes.put(image, (long) png.length);
                size += png.length;
            }
        }
        Entry previous = own(player, key);
        if (previous != null && previous.image.equals(image) && previous.data.textHash.equals(data.textHash))
            return previous;
        JsonObject record = data.json();
        record.addProperty("player", player.toString());
        record.addProperty("key", key);
        record.addProperty("image", image);
        record.addProperty("shared", publicItem);
        append(record);
        synchronized (this) {
            restore(record);
            return own(player, key);
        }
    }

    public byte[] image(String hash) throws IOException {
        synchronized (this) {
            if (!images.contains(hash)) throw new IOException("icon_unavailable");
            imageSizes.get(hash);
            byte[] cached = imageMemory.get(hash);
            if (cached != null) return cached;
        }
        long start = System.nanoTime();
        Path path = imagePath(hash);
        if (Files.size(path) > PresentationData.MAX_PNG) throw new IOException("icon_unavailable");
        byte[] bytes = Files.readAllBytes(path);
        dev.gtnh.webaccount.WebPerformance.record("image.read", System.nanoTime() - start);
        synchronized (this) {
            // Eviction may have removed the image while disk IO was in progress.
            if (!images.contains(hash)) throw new IOException("icon_unavailable");
            if (!imageMemory.containsKey(hash)) {
                imageMemory.put(hash, bytes);
                memoryBytes += bytes.length;
                while (memoryBytes > 8388608) {
                    String oldest = imageMemory.keySet()
                        .iterator()
                        .next();
                    memoryBytes -= imageMemory.remove(oldest).length;
                }
            }
        }
        return bytes;
    }

    private void append(JsonObject record) throws IOException {
        append(record.toString() + "\n");
    }

    private void append(String records) throws IOException {
        Path journal = directory.resolve("index.jsonl");
        byte[] bytes = records.getBytes(StandardCharsets.UTF_8);
        if (Files.exists(journal) && Files.size(journal) + bytes.length >= nextCompaction) compact();
        Files.write(journal, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /** The threshold triggers compaction, never rejection of a valid current catalog. */
    private void compact() throws IOException {
        java.util.List<SnapshotEntry> rows = new java.util.ArrayList<>();
        Map<UUID, Boolean> preferences;
        synchronized (this) {
            preferences = new HashMap<>(enabled);
            // Preserve each key's public source order, including its original preferred provider.
            for (Map.Entry<String, java.util.LinkedHashMap<UUID, Entry>> sources : sharedSources.entrySet())
                for (Entry entry : sources.getValue()
                    .values()) rows.add(new SnapshotEntry(sources.getKey(), entry));
            for (Map<String, Entry> entries : players.values()) for (Map.Entry<String, Entry> row : entries.entrySet())
                if (!row.getValue().publicItem) rows.add(new SnapshotEntry(row.getKey(), row.getValue()));
        }
        Path temporary = directory.resolve("index.jsonl.tmp"), journal = directory.resolve("index.jsonl");
        try (java.io.BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
            for (Map.Entry<UUID, Boolean> preference : preferences.entrySet()) {
                JsonObject record = new JsonObject();
                record.addProperty(
                    "player",
                    preference.getKey()
                        .toString());
                record.addProperty("enabled", preference.getValue());
                writer.write(record.toString());
                writer.newLine();
            }
            for (SnapshotEntry row : rows) {
                JsonObject record = row.entry.data.json();
                record.addProperty("player", row.entry.player.toString());
                record.addProperty("key", row.key);
                record.addProperty("image", row.entry.image);
                record.addProperty("shared", row.entry.publicItem);
                writer.write(record.toString());
                writer.newLine();
            }
        }
        try {
            Files.move(temporary, journal, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
            Files.move(temporary, journal, StandardCopyOption.REPLACE_EXISTING);
        }
        nextCompaction = Math.max(compactThreshold, Files.size(journal) * 2);
    }

    private static final class SnapshotEntry {

        final String key;
        final Entry entry;

        SnapshotEntry(String key, Entry entry) {
            this.key = key;
            this.entry = entry;
        }
    }

    private void restore(JsonObject record) {
        UUID player = UUID.fromString(
            record.get("player")
                .getAsString());
        if (record.has("enabled")) {
            enabled.put(
                player,
                record.get("enabled")
                    .getAsBoolean());
            return;
        }
        String key = record.get("key")
            .getAsString(),
            image = record.get("image")
                .getAsString();
        if (!PresentationData.validHash(key) || !image.isEmpty() && !PresentationData.validHash(image))
            throw new IllegalArgumentException();
        // Eviction or a missing PNG must never discard translated/searchable text.
        Entry entry = new Entry(
            player,
            image,
            PresentationData.parse(record),
            record.get("shared")
                .getAsBoolean());
        players.computeIfAbsent(player, ignored -> new HashMap<>())
            .put(key, entry);
        Entry fallback = shared.get(key);
        if (record.get("shared")
            .getAsBoolean()) {
            sharedSources.computeIfAbsent(key, ignored -> new java.util.LinkedHashMap<>())
                .put(player, entry);
            if (fallback == null || fallback.player.equals(player)) shared.put(key, entry);
        } else {
            java.util.LinkedHashMap<UUID, Entry> sources = sharedSources.get(key);
            if (sources != null) {
                sources.remove(player);
                if (sources.isEmpty()) {
                    sharedSources.remove(key);
                    shared.remove(key);
                } else shared.put(
                    key,
                    sources.values()
                        .iterator()
                        .next());
            }
        }
    }

    public static void validatePng(byte[] png, String hash) throws IOException {
        if (png == null || png.length < 24
            || png.length > PresentationData.MAX_PNG
            || !PresentationData.hash(png)
                .equals(hash))
            throw new IOException("invalid_png");
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(png))) {
            java.util.Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("invalid_png");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (!reader.getFormatName()
                    .equalsIgnoreCase("png") || width < 16 || width > 256 || height != width)
                    throw new IOException("invalid_png");
                reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }
}
