package sun.gtnhprobe;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.io.*;
import java.util.concurrent.LinkedBlockingQueue;

/** Loaded by the bootstrap loader so transformed mods share one counter set. */
public final class Metrics {
    public static final String[] NAMES = {
        "world_render", "terrain_setup", "mesh_upload", "chunk_update", "main_queue",
        "terrain_draw", "tile_render", "tile_dispatch", "mesh_build", "deferred_wait",
        "gt_block_mesh", "gt_event", "gt_redraw", "client_tick", "texture_animation",
        "translucent_sort", "schedule_rebuild", "graph_search", "chunk_packet", "block_packet",
        "display_update", "idle_work", "entities", "light_update",
        "game_loop", "camera_and_gui", "swap_buffers", "fps_sync", "network_poll",
        "scheduled_tasks", "server_tick", "light_propagation", "world_tick", "hud", "gui", "framebuffer_blit"
    };
    private static final int N = NAMES.length;
    private static final ThreadLocal<long[]> LOCAL = new ThreadLocal<long[]>() {
        @Override protected long[] initialValue() { return new long[N * 2 + 16]; }
    };
    private static final LongAdder[] BACKGROUND = new LongAdder[N * 2];
    private static final ConcurrentHashMap<String, long[]> TILES = new ConcurrentHashMap<>();
    public static volatile boolean enabled;
    public static volatile boolean detail = true;
    public static volatile boolean skipTileRender;
    public static volatile boolean freezeRebuild;
    public static volatile boolean suppressGtRedraw;
    public interface Listener { void enter(int id); void exit(int id); }
    public static volatile Listener listener;
    private static DataOutputStream trace;
    static {
        String path = System.getProperty("frame.probe.trace");
        if (path != null) try {
            final AsyncOutput stream = new AsyncOutput(path);
            trace = new DataOutputStream(new BufferedOutputStream(stream, 1 << 18));
            Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() { public void run() { flush(); stream.finish(); } }));
        } catch (IOException e) { throw new RuntimeException(e); }
        enabled = Boolean.getBoolean("frame.probe.server");
    }
    static { for (int i = 0; i < BACKGROUND.length; i++) BACKGROUND[i] = new LongAdder(); }
    private Metrics() {}
    /** Disk writes never run on the game or server thread. */
    public static final class AsyncOutput extends OutputStream {
        private final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
        private final byte[] stop = new byte[0];
        private final Thread worker;
        private volatile IOException failure;
        public AsyncOutput(String path) throws IOException {
            final OutputStream file = new BufferedOutputStream(new FileOutputStream(path), 1 << 20);
            worker = new Thread(new Runnable() { public void run() {
                try {
                    for (;;) { byte[] bytes = queue.take(); if (bytes == stop) break; if (bytes.length == 0) file.flush(); else file.write(bytes); }
                    file.close();
                } catch (Exception e) { failure = new IOException(e); }
            } }, "FrameProbe disk writer");
            worker.setDaemon(true); worker.start();
        }
        @Override public void write(int v) throws IOException { write(new byte[]{(byte)v}); }
        @Override public void write(byte[] b, int off, int len) throws IOException {
            if (failure != null) throw failure;
            queue.add(Arrays.copyOfRange(b, off, off + len));
        }
        @Override public void flush() { queue.add(new byte[0]); }
        public void finish() { queue.add(stop); try { worker.join(10000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
    }
    public static long begin() { return enabled ? System.nanoTime() : 0; }
    public static long begin(int id) {
        if (!enabled || (!detail && id != 24)) return 0;
        Listener l = listener;
        if (l != null && hooked(id) && Thread.currentThread().getName().equals("Client thread")) l.enter(id);
        return System.nanoTime();
    }
    public static void end(int id, long begin) {
        if (begin == 0 || !enabled) return;
        long elapsed = System.nanoTime() - begin;
        if (Thread.currentThread().getName().equals("Client thread")) {
            long[] a = LOCAL.get(); a[id * 2]++; a[id * 2 + 1] += elapsed;
        } else { BACKGROUND[id * 2].increment(); BACKGROUND[id * 2 + 1].add(elapsed); }
        if (trace != null && elapsed >= 50_000 && id != 7 && id != 10 && id != 11 && id != 12 && id != 16) {
            synchronized (Metrics.class) {
                try { trace.writeLong(begin); trace.writeLong(elapsed); trace.writeInt(id); trace.writeLong(Thread.currentThread().getId()); }
                catch (IOException e) { throw new RuntimeException(e); }
            }
        }
        Listener l = listener;
        if (l != null && hooked(id) && Thread.currentThread().getName().equals("Client thread")) l.exit(id);
    }
    private static boolean hooked(int id) { return id == 24 || id == 25 || id == 5 || id == 6 || id == 35; }
    public static synchronized void flush() { if (trace != null) try { trace.flush(); } catch (IOException e) { throw new RuntimeException(e); } }
    public static void event(int id) {
        if (enabled && detail && Thread.currentThread().getName().equals("Client thread") && id >= 0 && id < 16) LOCAL.get()[N * 2 + id]++;
    }
    public static boolean gate(int id) {
        if (id == 6) return skipTileRender;
        if (id == 16) return freezeRebuild;
        return id == 12 && suppressGtRedraw && Thread.currentThread().getName().equals("Client thread");
    }
    public static void tile(Object tile, long begin) {
        if (begin == 0 || !enabled || tile == null) return;
        String key = tile.getClass().getName();
        long[] a = TILES.get(key);
        if (a == null) { long[] fresh = new long[2]; long[] old = TILES.putIfAbsent(key, fresh); a = old == null ? fresh : old; }
        a[0]++; a[1] += System.nanoTime() - begin;
    }
    public static long[] snapshot() {
        long[] a = LOCAL.get(), result = Arrays.copyOf(a, N * 4 + 16);
        Arrays.fill(a, 0);
        for (int i = 0; i < N * 2; i++) result[N * 2 + 16 + i] = BACKGROUND[i].sumThenReset();
        return result;
    }
    public static String tileSummary() {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, long[]> e : TILES.entrySet()) {
            long[] a = e.getValue(); s.append(e.getKey()).append(',').append(a[0]).append(',').append(a[1]).append('\n');
        }
        TILES.clear(); return s.toString();
    }
}
