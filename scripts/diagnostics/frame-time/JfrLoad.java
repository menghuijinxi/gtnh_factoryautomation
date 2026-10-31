import java.nio.file.*;
import java.io.*;
import jdk.jfr.consumer.*;
/** Export machine/JVM CPU load already recorded by JFR, without live polling. */
public class JfrLoad {
    public static void main(String[] args) throws Exception {
        try (RecordingFile f=new RecordingFile(Path.of(args[0]));PrintWriter o=new PrintWriter(Files.newBufferedWriter(Path.of(args[1])))) {
            o.println("epoch_ns,machine_total,jvm_user,jvm_system");
            while(f.hasMoreEvents()) { RecordedEvent e=f.readEvent();if(!e.getEventType().getName().equals("jdk.CPULoad"))continue;
                long epoch=e.getStartTime().getEpochSecond()*1_000_000_000L+e.getStartTime().getNano();
                o.println(epoch+","+e.getFloat("machineTotal")+","+e.getFloat("jvmUser")+","+e.getFloat("jvmSystem"));
            }
        }
    }
}
