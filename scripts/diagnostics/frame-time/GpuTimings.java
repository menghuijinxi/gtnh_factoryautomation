package dev.gtnh.frameprobe;

import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

/** Asynchronous timestamp pairs. Never requests a result before AVAILABLE is true. */
final class GpuTimings {
    private final BufferedWriter writer;
    private final ArrayDeque<Integer> free = new ArrayDeque<>();
    private final ArrayDeque<Span> pending = new ArrayDeque<>();
    private final Span[] open = new Span[36];
    private long frame;
    private String phase;
    private static final class Span {
        int id, a, b; long frame, cpu; String phase;
    }
    GpuTimings(Path output) throws IOException {
        final sun.gtnhprobe.Metrics.AsyncOutput stream = new sun.gtnhprobe.Metrics.AsyncOutput(output.resolve("gpu-timestamps.csv").toString());
        writer = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8), 1 << 16);
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() { public void run() {
            try { writer.flush(); } catch (Exception ignored) {} stream.finish();
        } }));
        writer.write("frame_id,phase,cpu_nano,id,gpu_start_ns,gpu_end_ns,gpu_ms\n");
    }
    private int query() { return free.isEmpty() ? GL15.glGenQueries() : free.removeFirst(); }
    void frame(long number, String name) { frame = number; phase = name; poll(); }
    void enter(int id) {
        if (id != 25 && id != 5 && id != 6 && id != 35) return;
        Span s = new Span(); s.id = id; s.a = query(); s.b = query(); s.frame = frame; s.phase = phase; s.cpu = System.nanoTime();
        open[id] = s; GL33.glQueryCounter(s.a, GL33.GL_TIMESTAMP);
    }
    void exit(int id) {
        if (id >= open.length || open[id] == null) return;
        Span s = open[id]; open[id] = null;
        GL33.glQueryCounter(s.b, GL33.GL_TIMESTAMP); pending.addLast(s);
    }
    private void poll() {
        try {
            while (!pending.isEmpty()) {
                Span s = pending.peekFirst();
                if (GL15.glGetQueryObjecti(s.b, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) break;
                pending.removeFirst();
                long a = GL33.glGetQueryObjectui64(s.a, GL15.GL_QUERY_RESULT), b = GL33.glGetQueryObjectui64(s.b, GL15.GL_QUERY_RESULT);
                writer.write(s.frame + "," + s.phase + "," + s.cpu + "," + s.id + "," + a + "," + b + "," + (b-a)/1e6 + "\n");
                free.addLast(s.a); free.addLast(s.b);
            }
        } catch (IOException e) { throw new RuntimeException(e); }
    }
    void flush() throws IOException { writer.flush(); }
}
