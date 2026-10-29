package dev.gtnh.portprobe;

import java.util.concurrent.atomic.AtomicLong;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class ProbeSettings {

    public static final String VERSION = "0.7.38";
    public static final Logger LOG = LogManager.getLogger("SinglePortHttpProbe");
    public static volatile boolean enabled = true;
    public static volatile boolean logRequests = true;
    public static volatile int downloadBytesPerSecond = 2 * 1024 * 1024;
    public static volatile int presentationImageCacheMiB = 1024;
    private static final AtomicLong lastDetectionLog = new AtomicLong();
    private static final AtomicLong lastRequestLog = new AtomicLong();
    private static final AtomicLong lastTlsLog = new AtomicLong();
    private static final AtomicLong lastTlsDetectionLog = new AtomicLong();

    public static void tls(Object remote, String result) {
        AtomicLong limiter = result.startsWith("handshake_") ? lastTlsLog : lastTlsDetectionLog;
        if (logRequests && mayLog(limiter)) LOG.info("TLS connection on Minecraft port from {}: {}", remote, result);
    }

    private ProbeSettings() {}

    public static void detected(Object remote) {
        if (logRequests && mayLog(lastDetectionLog))
            LOG.info("HTTP connection detected on Minecraft port from {}", remote);
    }

    public static void request(Object remote, String method, int status) {
        if (logRequests && mayLog(lastRequestLog))
            LOG.info("HTTP request received from {}: method={}, status={}", remote, method, status);
    }

    private static boolean mayLog(AtomicLong last) {
        long now = System.currentTimeMillis();
        long previous = last.get();
        return now - previous >= 1000 && last.compareAndSet(previous, now);
    }
}
