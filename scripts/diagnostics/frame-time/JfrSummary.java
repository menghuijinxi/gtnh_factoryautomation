import java.nio.file.*;
import java.io.*;
import java.util.*;
import jdk.jfr.consumer.*;

/** Export samples and pauses without materializing a large JSON recording. */
public class JfrSummary {
    public static void main(String[] args) throws Exception {
        try (RecordingFile file = new RecordingFile(Path.of(args[0]));
             PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[1])))) {
            out.println("timestamp\tevent\tthread\tduration_ms\tstack");
            while (file.hasMoreEvents()) {
                RecordedEvent e = file.readEvent();
                String type = e.getEventType().getName();
                if (!(type.equals("jdk.ExecutionSample") || type.equals("jdk.NativeMethodSample")
                    || type.equals("jdk.GCPhasePause") || type.equals("jdk.GarbageCollection")
                    || type.equals("jdk.JavaMonitorEnter") || type.equals("jdk.ThreadPark"))) continue;
                RecordedThread thread = type.endsWith("Sample") ? e.getThread("sampledThread") : e.getThread();
                StringBuilder stack = new StringBuilder();
                RecordedStackTrace trace = e.getStackTrace();
                if (trace != null) for (RecordedFrame frame : trace.getFrames()) {
                    RecordedMethod m = frame.getMethod();
                    if (stack.length() > 0) stack.append(';');
                    stack.append(m.getType().getName()).append('.').append(m.getName());
                }
                out.println(e.getStartTime() + "\t" + type + "\t" + (thread == null ? "" : thread.getJavaName())
                    + "\t" + e.getDuration().toNanos() / 1e6 + "\t" + stack);
            }
        }
    }
}
