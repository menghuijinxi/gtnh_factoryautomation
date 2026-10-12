package dev.gtnh.portprobe.cert;

import java.io.IOException;
import java.net.IDN;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;

import net.minecraftforge.common.config.Configuration;

import dev.gtnh.portprobe.ProbeSettings;
import dev.gtnh.portprobe.ProbeTls;

/** One daemon worker per server; no world access and no additional listening sockets. */
public final class CertificateManager implements AutoCloseable {

    static final long CHECK_INTERVAL = 12 * 60 * 60 * 1000L;
    static final String PRODUCTION = "https://acme-v02.api.letsencrypt.org/directory";
    static final String STAGING = "https://acme-staging-v02.api.letsencrypt.org/directory";
    public static volatile String state = "manual";

    static final class Options {

        final String domain;
        final String zone;
        final String id;
        final String secret;
        final String email;
        final boolean staging;
        final boolean acceptTerms;

        Options(String domain, String zone, String id, String secret, String email, boolean staging,
            boolean acceptTerms) {
            this.domain = hostname(domain);
            this.zone = hostname(zone);
            if (!this.domain.equals(this.zone) && !this.domain.endsWith("." + this.zone))
                throw new IllegalArgumentException("domain_outside_dns_zone");
            this.id = id.trim();
            this.secret = secret.trim();
            this.email = email.trim();
            this.staging = staging;
            this.acceptTerms = acceptTerms;
        }

        private static String hostname(String value) {
            String name = IDN.toASCII(value.trim(), IDN.USE_STD3_ASCII_RULES)
                .toLowerCase(Locale.ROOT);
            if (name.length() > 253 || !name.matches("[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?") || !name.contains("."))
                throw new IllegalArgumentException("invalid_certificate_domain");
            for (String label : name.split("\\."))
                if (label.isEmpty() || label.length() > 63 || label.startsWith("-") || label.endsWith("-"))
                    throw new IllegalArgumentException("invalid_certificate_domain");
            return name;
        }
    }

    private final Options options;
    final CertificateStore store;
    private final CertificateHttp.Transport http;
    private final DnsPropagation.Resolver resolver;
    private final AcmeClient.Waiter waiter;
    private final ScheduledExecutorService worker;
    private final Object lifecycle = new Object();
    private volatile boolean stopped;
    private int failures;
    private boolean started;

    public static boolean enabled(Configuration config) {
        return config.getBoolean(
            "enabled",
            "acme",
            false,
            "Automatically issue and renew via Alibaba DNS-01. Restart after editing.");
    }

    public static CertificateManager configure(Configuration config, Path game) throws Exception {
        Options options = new Options(
            config.getString("domain", "acme", "", "Certificate DNS hostname; no scheme or port."),
            config.getString("dnsZone", "acme", "", "Alibaba DNS managed zone, for example menghuijinxi.com."),
            config.getString("accessKeyId", "acme", "", "Alibaba RAM AccessKey ID. Server only."),
            config.getString("accessKeySecret", "acme", "", "Alibaba RAM AccessKey Secret. Never publish this file."),
            config.getString("contactEmail", "acme", "", "Optional ACME contact email; may be empty."),
            config.getBoolean("staging", "acme", false, "Use an untrusted test CA with separate storage."),
            config.getBoolean(
                "acceptTerms",
                "acme",
                false,
                "Server operator accepts the Let's Encrypt subscriber agreement."));
        return new CertificateManager(
            options,
            game,
            CertificateHttp.HTTPS,
            DnsPropagation.withHttpsFallback(DnsPropagation.AUTHORITATIVE, CertificateHttp.HTTPS),
            Thread::sleep);
    }

    CertificateManager(Options options, Path game, CertificateHttp.Transport http, DnsPropagation.Resolver resolver,
        AcmeClient.Waiter waiter) throws Exception {
        this.options = options;
        this.http = http;
        this.resolver = resolver;
        this.waiter = waiter;
        Path directory = game.resolve("config/singleport-acme-private")
            .resolve(options.domain)
            .resolve(options.staging ? "staging" : "production");
        store = new CertificateStore(directory, options.domain, options.staging);
        worker = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "SinglePortCertificateIO");
            thread.setDaemon(true);
            return thread;
        });
        try {
            X509Certificate existing = store.existing(true);
            state = existing == null ? "awaiting_certificate" : options.staging ? "staging_ready" : "ready";
        } catch (Exception error) {
            state = "awaiting_certificate";
            ProbeSettings.LOG.warn(
                "Managed certificate unavailable; background issuance will recover ({})",
                error.getClass()
                    .getSimpleName());
        }
    }

    public void start() {
        synchronized (lifecycle) {
            if (started || stopped) return;
            started = true;
            schedule(0);
        }
    }

    private void schedule(long delay) {
        if (!stopped) worker.schedule(() -> {
            try {
                long next = check();
                synchronized (lifecycle) {
                    if (!stopped) schedule(next);
                }
            } finally {
                if (stopped) store.close();
            }
        }, delay, TimeUnit.MILLISECONDS);
    }

    long check() {
        if (stopped) return CHECK_INTERVAL;
        if (options.id.isEmpty() || options.secret.isEmpty() || !options.acceptTerms) {
            state = "configuration_required";
            ProbeSettings.LOG
                .warn("ACME needs accessKeyId, accessKeySecret and acceptTerms=true in singleporthttpprobe-tls.cfg.");
            return CHECK_INTERVAL;
        }
        AliDns dns = new AliDns(
            options.zone,
            options.id,
            options.secret,
            http,
            store.directory.resolve("dns-record.json"));
        long retry = CHECK_INTERVAL;
        try {
            dns.cleanup(); // Recover our exact record after a crash, before creating another one.
            KeyPair accountKey = CertificateKeys.persistent(store.directory.resolve("account-key.pk8"));
            KeyPair certificateKey = CertificateKeys.persistent(store.directory.resolve("certificate-key.pk8"));
            AcmeClient client = new AcmeClient(
                http,
                options.staging ? STAGING : PRODUCTION,
                accountKey,
                store.directory.resolve("order.json"),
                waiter);
            X509Certificate current;
            try {
                current = store.existing(false);
            } catch (Exception invalid) {
                current = null;
            }
            long renewal = current == null ? 0 : CertificateStore.fallbackRenewal(current);
            if (current != null) try {
                renewal = Math.min(renewal, client.renewalTime(current));
            } catch (Exception unavailable) {
                ProbeSettings.LOG.warn(
                    "ACME renewal information unavailable; using certificate lifetime fallback ({})",
                    unavailable.getClass()
                        .getSimpleName());
            }
            if (current != null && !Files.exists(store.directory.resolve("order.json"))
                && System.currentTimeMillis() < renewal) {
                failures = 0;
                state = options.staging ? "staging_ready" : "ready";
                return Math.max(60000, Math.min(CHECK_INTERVAL, renewal - System.currentTimeMillis()));
            }
            state = "issuing";
            ProbeSettings.LOG.info(
                "Requesting {} certificate for {} using Alibaba DNS-01",
                options.staging ? "staging" : "production",
                options.domain);
            List<X509Certificate> chain = client
                .issue(options.domain, options.zone, options.email, certificateKey, dns, resolver, current);
            SSLContext next = store.prepare(certificateKey, chain);
            synchronized (lifecycle) {
                if (stopped) return CHECK_INTERVAL;
                ProbeTls.install(next);
                state = options.staging ? "staging_ready" : "ready";
            }
            Files.deleteIfExists(store.directory.resolve("order.json"));
            failures = 0;
            ProbeSettings.LOG.info(
                "HTTPS certificate for {} active until {}; new connections use it without a server restart.",
                options.domain,
                chain.get(0)
                    .getNotAfter()
                    .toInstant());
        } catch (InterruptedException interrupted) {
            Thread.currentThread()
                .interrupt();
        } catch (Exception error) {
            state = "retry_pending";
            long[] delays = { 60000, 600000, 6000000, CHECK_INTERVAL };
            retry = delays[Math.min(failures++, delays.length - 1)];
            if (error instanceof CertificateHttp.Failure)
                retry = Math.max(retry, ((CertificateHttp.Failure) error).retryAt - System.currentTimeMillis());
            String reason = error instanceof CertificateHttp.Failure || error instanceof IOException
                ? error.getMessage()
                : error.getClass()
                    .getSimpleName();
            // Do not log server response bodies, requests, URLs containing parameters, or credentials.
            if (reason == null || !reason.matches("[A-Za-z0-9_.:-]{1,160}")) reason = error.getClass()
                .getSimpleName();
            ProbeSettings.LOG.warn(
                "Certificate issuance/renewal failed ({}); retaining previous TLS context and retrying in {} seconds.",
                reason,
                retry / 1000);
        } finally {
            if (!Thread.currentThread()
                .isInterrupted()) try {
                    dns.cleanup();
                } catch (Exception cleanupFailure) {
                    ProbeSettings.LOG.warn(
                        "ACME TXT cleanup pending; its saved record will be retried ({})",
                        cleanupFailure.getClass()
                            .getSimpleName());
                    if (failures == 0) retry = Math.min(retry, 600000);
                }
        }
        return retry;
    }

    @Override
    public void close() {
        synchronized (lifecycle) {
            stopped = true;
            worker.shutdownNow();
        }
        if (!started) store.close();
        state = "stopped";
    }
}
