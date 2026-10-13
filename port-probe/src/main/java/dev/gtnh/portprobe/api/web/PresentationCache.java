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

        Entry(UUID player, String image, PresentationData data) {
            this.player = player;
            this.image = image;
            this.data = data;
        }
    }

    private final Path directory;
    private final long capacity;
    private long size;
    private final Map<UUID, Boolean> enabled = new HashMap<>();
    private final Map<UUID, Map<String, Entry>> players = new HashMap<>();
    private final Map<String, Entry> shared = new HashMap<>();
    private final Map<String, java.util.LinkedHashMap<UUID, Entry>> sharedSources = new HashMap<>();
    private final Set<String> images = new HashSet<>();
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

    public PresentationCache(Path world, long capacity) throws IOException {
        this.directory = world.resolve("data/singleport-presentations");
        this.capacity = capacity;
        Files.createDirectories(directory.resolve("images"));
        try (java.nio.file.DirectoryStream<Path> files = Files
            .newDirectoryStream(directory.resolve("images"), "*.png")) {
            for (Path file : files) {
                String hash = file.getFileName()
                    .toString()
                    .replaceFirst("\\.png$", "");
                if (PresentationData.validHash(hash) && Files.size(file) <= PresentationData.MAX_PNG) {
                    images.add(hash);
                    size += Files.size(file);
                }
            }
        }
        Path journal = directory.resolve("index.jsonl");
        if (Files.exists(journal)) {
            // Ignore an incomplete final record left by a terminated process.
            try (java.io.RandomAccessFile reader = new java.io.RandomAccessFile(journal.toFile(), "rw")) {
                long complete = 0;
                for (String line; (line = reader.readLine()) != null;) {
                    long next = reader.getFilePointer();
                    reader.seek(next - 1);
                    if (reader.read() != '\n') {
                        reader.setLength(complete);
                        break;
                    }
                    reader.seek(next);
                    if (line.length() > 16384) throw new IOException("presentation_index_too_large");
                    try {
                        JsonObject record = new JsonParser()
                            .parse(new String(line.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8))
                            .getAsJsonObject();
                        restore(record);
                    } catch (RuntimeException invalid) {
                        throw new IOException("presentation_index_invalid", invalid);
                    }
                    complete = next;
                }
            }
        }
    }

    public synchronized boolean enabled(UUID player) {
        return enabled.getOrDefault(player, false);
    }

    public synchronized Entry own(UUID player, String key) {
        Map<String, Entry> entries = players.get(player);
        return entries == null ? null : entries.get(key);
    }

    public synchronized Entry shared(String key) {
        return shared.get(key);
    }

    public synchronized Entry shared(String key, UUID excludedPlayer) {
        Entry selected = shared.get(key);
        if (selected == null || !selected.player.equals(excludedPlayer)) return selected;
        Map<UUID, Entry> sources = sharedSources.get(key);
        if (sources != null)
            for (Entry entry : sources.values()) if (!entry.player.equals(excludedPlayer)) return entry;
        return null;
    }

    public synchronized boolean hasImage(String hash) {
        return images.contains(hash);
    }

    public synchronized Entry sharedImage(String key, UUID excludedPlayer) {
        Map<UUID, Entry> sources = sharedSources.get(key);
        if (sources != null) for (Entry entry : sources.values())
            if (!entry.player.equals(excludedPlayer) && !entry.image.isEmpty()) return entry;
        return null;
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
            if (size + png.length > capacity) throw new IOException("presentation_cache_full");
            Path target = directory.resolve("images/" + image + ".png");
            Path temporary = directory.resolve("images/" + image + ".tmp");
            Files.write(temporary, png);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            synchronized (this) {
                images.add(image);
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
        if (!hasImage(hash)) throw new IOException("icon_unavailable");
        synchronized (this) {
            byte[] cached = imageMemory.get(hash);
            if (cached != null) return cached;
        }
        Path path = directory.resolve("images/" + hash + ".png");
        if (Files.size(path) > PresentationData.MAX_PNG) throw new IOException("icon_unavailable");
        byte[] bytes = Files.readAllBytes(path);
        synchronized (this) {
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
        if (Files.exists(journal) && Files.size(journal) > 67108864) throw new IOException("presentation_cache_full");
        Files.write(
            journal,
            records.getBytes(StandardCharsets.UTF_8),
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND);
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
        if (!image.isEmpty() && !images.contains(image)) return;
        Entry entry = new Entry(player, image, PresentationData.parse(record));
        players.computeIfAbsent(player, ignored -> new HashMap<>())
            .put(key, entry);
        Entry fallback = shared.get(key);
        if (record.get("shared")
            .getAsBoolean()) {
            sharedSources.computeIfAbsent(key, ignored -> new java.util.LinkedHashMap<>())
                .put(player, entry);
            if (fallback == null || fallback.player.equals(player)) shared.put(key, entry);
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
