package dev.gtnh.portprobe;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;

public final class TlsTestSupport implements AutoCloseable {

    private final Path directory;
    public final Path keys;
    private final Path log;
    public static final char[] PASSWORD = "test-only".toCharArray();
    final SSLContext client;

    public TlsTestSupport() throws Exception {
        directory = Files.createTempDirectory("gtnh-tls-test-");
        keys = directory.resolve("test.p12");
        log = directory.resolve("keytool.log");
        Path keytool = Paths.get(System.getProperty("java.home"), "bin", "keytool.exe");
        if (!Files.isRegularFile(keytool)) keytool = keytool.resolveSibling("keytool");
        Process process = new ProcessBuilder(
            keytool.toString(),
            "-genkeypair",
            "-alias",
            "probe",
            "-keyalg",
            "RSA",
            "-keysize",
            "2048",
            "-sigalg",
            "SHA256withRSA",
            "-dname",
            "CN=localhost",
            "-ext",
            "SAN=dns:localhost,ip:127.0.0.1",
            "-validity",
            "2",
            "-storetype",
            "PKCS12",
            "-keystore",
            keys.toString(),
            "-storepass",
            "test-only",
            "-keypass",
            "test-only",
            "-noprompt").redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IllegalStateException("keytool timed out");
        }
        if (process.exitValue() != 0) throw new IllegalStateException(
            "keytool failed: " + new String(Files.readAllBytes(log), java.nio.charset.StandardCharsets.UTF_8));
        KeyStore trusted = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(keys)) {
            trusted.load(input, PASSWORD);
        }
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(trusted);
        client = SSLContext.getInstance("TLS");
        client.init(null, trust.getTrustManagers(), null);
    }

    public SSLSocket connect(int port) throws Exception {
        SSLSocket socket = (SSLSocket) client.getSocketFactory()
            .createSocket();
        socket.connect(new java.net.InetSocketAddress("127.0.0.1", port), 3000);
        socket.setSoTimeout(5000);
        SSLParameters parameters = socket.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        socket.setSSLParameters(parameters);
        socket.startHandshake();
        return socket;
    }

    @Override
    public void close() throws Exception {
        Files.deleteIfExists(keys);
        Files.deleteIfExists(log);
        Files.deleteIfExists(directory);
    }
}
