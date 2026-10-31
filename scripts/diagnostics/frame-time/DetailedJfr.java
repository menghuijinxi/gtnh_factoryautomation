import java.nio.file.*;
import java.io.*;
import jdk.jfr.consumer.*;

/** Stream sampled stacks and off-CPU/GC events for frame correlation. */
public class DetailedJfr {
    public static void main(String[] args) throws Exception {
        try (RecordingFile file = new RecordingFile(Path.of(args[0]));
             PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[1])))) {
            out.println("epoch_ns\tevent\tthread_id\tthread\tduration_ms\tstack");
            while (file.hasMoreEvents()) {
                RecordedEvent e = file.readEvent(); String type=e.getEventType().getName();
                boolean sample=type.equals("jdk.ExecutionSample")||type.equals("jdk.NativeMethodSample");
                if (!(sample || type.equals("jdk.GCPhasePause") || type.equals("jdk.GarbageCollection")
                    || type.equals("jdk.JavaMonitorEnter") || type.equals("jdk.ThreadPark") || type.equals("jdk.ThreadSleep")
                    || type.equals("jdk.SocketRead") || type.equals("jdk.SafepointBegin") || type.equals("jdk.ExecuteVMOperation"))) continue;
                RecordedThread thread=sample?e.getThread("sampledThread"):e.getThread();
                if (sample && thread != null && !(thread.getJavaName().equals("Client thread")||thread.getJavaName().equals("Server thread")||thread.getJavaName().startsWith("Netty"))) continue;
                StringBuilder s=new StringBuilder(); RecordedStackTrace trace=e.getStackTrace();
                if (trace != null) for (RecordedFrame f:trace.getFrames()) {
                    if (s.length()>0) s.append(';');
                    s.append(f.getMethod().getType().getName()).append('.').append(f.getMethod().getName());
                }
                long epoch=e.getStartTime().getEpochSecond()*1_000_000_000L+e.getStartTime().getNano();
                out.println(epoch+"\t"+type+"\t"+(thread==null?0:thread.getJavaThreadId())+"\t"+(thread==null?"":thread.getJavaName())+"\t"+e.getDuration().toNanos()/1e6+"\t"+s);
            }
        }
    }
}
