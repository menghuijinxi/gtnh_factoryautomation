import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import jdk.jfr.consumer.*;

/** Print substantial client monitor contention with the recorded previous owner. */
public class LockEvidence {
    public static void main(String[] args) throws Exception {
        List<RecordedEvent> waits = new ArrayList<>();
        try (RecordingFile file = new RecordingFile(Path.of(args[0]))) {
            while (file.hasMoreEvents()) {
                RecordedEvent e = file.readEvent();
                if (!e.getEventType().getName().equals("jdk.JavaMonitorEnter")
                    || e.getDuration().toMillis() < 50 || e.getThread() == null
                    || !e.getThread().getJavaName().equals("Client thread")) continue;
                waits.add(e);
                RecordedThread owner = e.getThread("previousOwner");
                System.out.println(e.getStartTime() + " " + e.getDuration().toNanos()/1e6
                    + " ms monitor=" + e.getClass("monitorClass").getName()
                    + " previousOwner=" + (owner == null ? "unknown" : owner.getJavaName()));
                if (e.getStackTrace() != null) e.getStackTrace().getFrames().stream().limit(4)
                    .forEach(f -> System.out.println("  " + f.getMethod().getType().getName() + "." + f.getMethod().getName()));
            }
        }
        for (RecordedEvent wait : waits) {
            RecordedThread owner = wait.getThread("previousOwner");
            if (owner == null) continue;
            Map<String,Integer> stacks = new HashMap<>();
            try (RecordingFile file = new RecordingFile(Path.of(args[0]))) {
                while (file.hasMoreEvents()) {
                    RecordedEvent e = file.readEvent();
                    if (!(e.getEventType().getName().equals("jdk.ExecutionSample")
                        || e.getEventType().getName().equals("jdk.NativeMethodSample"))) continue;
                    Instant time = e.getStartTime();
                    RecordedThread sampled = e.getThread("sampledThread");
                    if (time.isBefore(wait.getStartTime()) || time.isAfter(wait.getEndTime())
                        || sampled == null || sampled.getJavaThreadId() != owner.getJavaThreadId()
                        || e.getStackTrace() == null) continue;
                    StringBuilder s = new StringBuilder();
                    e.getStackTrace().getFrames().stream().limit(10).forEach(f ->
                        s.append(f.getMethod().getType().getName()).append('.').append(f.getMethod().getName()).append(';'));
                    stacks.merge(s.toString(),1,Integer::sum);
                }
            }
            System.out.println("Previous-owner samples during contention (sampling, not a complete lock history):");
            stacks.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).limit(6)
                .forEach(e -> System.out.println(e.getValue()+" samples: "+e.getKey()));
        }
    }
}
