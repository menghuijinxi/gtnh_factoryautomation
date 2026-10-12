package dev.gtnh.portprobe;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.Enumeration;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;

import io.netty.handler.ssl.SslHandler;

public final class ProbeTls {

    private static volatile SSLContext active;

    private ProbeTls() {}

    public static void load(Path file, char[] password) throws Exception {
        SSLContext next;
        try (InputStream input = Files.newInputStream(file)) {
            next = prepare(input, password);
        }
        install(next);
    }

    public static SSLContext prepare(InputStream input, char[] password) throws Exception {
        KeyStore keys = KeyStore.getInstance("PKCS12");
        keys.load(input, password);
        int identities = 0;
        for (Enumeration<String> aliases = keys.aliases(); aliases.hasMoreElements();) {
            String alias = aliases.nextElement();
            if (!keys.isKeyEntry(alias)) continue;
            if (!(keys.getCertificate(alias) instanceof X509Certificate))
                throw new IllegalArgumentException("TLS key entry requires an X.509 certificate");
            ((X509Certificate) keys.getCertificate(alias)).checkValidity();
            identities++;
        }
        if (identities != 1)
            throw new IllegalArgumentException("TLS keystore requires exactly one private-key identity");
        KeyManagerFactory managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(keys, password);
        SSLContext next = SSLContext.getInstance("TLS");
        next.init(managers.getKeyManagers(), null, null);
        next.getServerSessionContext()
            .setSessionCacheSize(128);
        next.getServerSessionContext()
            .setSessionTimeout(300);
        return next;
    }

    public static void install(SSLContext context) {
        if (context == null) throw new IllegalArgumentException("TLS context must not be null");
        active = context;
    }

    public static boolean available() {
        return active != null;
    }

    public static void clear() {
        active = null;
    }

    static SslHandler handler() {
        SSLContext context = active;
        if (context == null) return null;
        SSLEngine engine = context.createSSLEngine();
        engine.setUseClientMode(false);
        // The target Netty is 4.0.10. Validate TLS 1.2 first, without changing the game's Netty dependency.
        engine.setEnabledProtocols(new String[] { "TLSv1.2" });
        SslHandler handler = new SslHandler(engine);
        handler.setHandshakeTimeoutMillis(10000);
        return handler;
    }
}
