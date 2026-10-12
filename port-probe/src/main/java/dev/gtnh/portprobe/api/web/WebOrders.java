package dev.gtnh.portprobe.api.web;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Durable intent log owned by the shared platform. A submit must wait for its intent's successful fsync. */
public final class WebOrders {

    private static ThreadPoolExecutor io;
    private static Path file;
    private static final Map<String, JsonObject> restored = new LinkedHashMap<>();

    private WebOrders() {}

    public static synchronized void start(Path world) throws Exception {
        close();
        file = world.resolve("data/singleport-web-orders.jsonl");
        Files.createDirectories(file.getParent());
        if (Files.exists(file))
            try (java.io.RandomAccessFile reader = new java.io.RandomAccessFile(file.toFile(), "rw")) {
                long size = reader.length(), complete = 0;
                boolean finalNewline = true;
                if (size > 0) {
                    reader.seek(size - 1);
                    finalNewline = reader.read() == '\n';
                    reader.seek(0);
                }
                for (String line; (line = reader.readLine()) != null;) {
                    if (reader.getFilePointer() == size && !finalNewline) {
                        // An interrupted append never became a durable intent. Remove its tail before appending.
                        reader.setLength(complete);
                        reader.getChannel()
                            .force(true);
                        break;
                    }
                    if (line.length() > 2000000) throw new IllegalStateException("order_log_corrupt");
                    line = new String(line.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
                    JsonObject order = new JsonParser().parse(line)
                        .getAsJsonObject();
                    restored.put(
                        order.get("id")
                            .getAsString(),
                        order);
                    if (restored.size() > 10000) restored.remove(
                        restored.keySet()
                            .iterator()
                            .next());
                    complete = reader.getFilePointer();
                }
            }
        io = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<Runnable>(128), r -> {
            Thread thread = new Thread(r, "SinglePortOrderIO");
            thread.setDaemon(true);
            return thread;
        });
    }

    public static synchronized Map<String, JsonObject> restored() {
        return new LinkedHashMap<>(restored);
    }

    public static CompletableFuture<Void> write(JsonObject snapshot) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        final byte[] data = (snapshot.toString() + "\n").getBytes(StandardCharsets.UTF_8);
        if (data.length > 2000000) {
            future.completeExceptionally(new WebFailure(413, "order_snapshot_too_large"));
            return future;
        }
        ThreadPoolExecutor executor = io;
        final Path destination = file;
        if (executor == null) {
            future.completeExceptionally(new WebFailure(503, "order_log_unavailable"));
            return future;
        }
        try {
            executor.execute(() -> {
                try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(
                    destination,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.APPEND)) {
                    java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(data);
                    while (buffer.hasRemaining()) channel.write(buffer);
                    channel.force(true);
                    future.complete(null);
                } catch (Exception error) {
                    future.completeExceptionally(error);
                }
            });
        } catch (Exception error) {
            future.completeExceptionally(error);
        }
        return future;
    }

    public static synchronized void close() {
        if (io != null) io.shutdown();
        io = null;
        restored.clear();
    }
}
