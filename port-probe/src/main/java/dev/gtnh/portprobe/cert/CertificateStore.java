package dev.gtnh.portprobe.cert;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.CertPathValidator;
import java.security.cert.CertificateFactory;
import java.security.cert.PKIXParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import dev.gtnh.portprobe.ProbeTls;

final class CertificateStore {

    final Path directory;
    final Path keys;
    private final char[] password;
    private final String domain;
    private final boolean staging;

    CertificateStore(Path directory, String domain, boolean staging) throws Exception {
        this.directory = directory;
        this.domain = domain;
        this.staging = staging;
        keys = directory.resolve("https.p12");
        Path passwordFile = directory.resolve("keystore-password.txt");
        if (!Files.exists(passwordFile)) {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            CertificateKeys.atomicWrite(
                passwordFile,
                CertificateKeys.base64(random)
                    .getBytes(StandardCharsets.US_ASCII));
        }
        password = new String(Files.readAllBytes(passwordFile), StandardCharsets.US_ASCII).toCharArray();
    }

    X509Certificate existing(boolean activate) throws Exception {
        if (!Files.exists(keys)) return null;
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (java.io.InputStream input = Files.newInputStream(keys)) {
            store.load(input, password);
        }
        X509Certificate certificate = (X509Certificate) store.getCertificate("https");
        if (certificate == null || !matches(certificate, domain))
            throw new IOException("stored_certificate_domain_mismatch");
        if (activate) ProbeTls.load(keys, password);
        return certificate;
    }

    SSLContext prepare(KeyPair pair, List<X509Certificate> chain) throws Exception {
        X509Certificate leaf = chain.get(0);
        leaf.checkValidity();
        if (!matches(leaf, domain)) throw new IOException("issued_certificate_domain_mismatch");
        if (!Arrays.equals(
            leaf.getPublicKey()
                .getEncoded(),
            pair.getPublic()
                .getEncoded()))
            throw new IOException("issued_certificate_key_mismatch");
        if (leaf.getBasicConstraints() != -1) throw new IOException("issued_certificate_is_ca");
        List<String> usage = leaf.getExtendedKeyUsage();
        if (usage != null && !usage.contains("1.3.6.1.5.5.7.3.1"))
            throw new IOException("issued_certificate_not_server_auth");
        for (int i = 0; i < chain.size(); i++) {
            chain.get(i)
                .checkValidity();
            if (i + 1 < chain.size()) chain.get(i)
                .verify(
                    chain.get(i + 1)
                        .getPublicKey());
        }
        if (!staging) validateTrust(chain);
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, password);
        store.setKeyEntry("https", pair.getPrivate(), password, chain.toArray(new X509Certificate[0]));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        store.store(output, password);
        byte[] bytes = output.toByteArray();
        SSLContext next = ProbeTls.prepare(new ByteArrayInputStream(bytes), password);
        CertificateKeys.atomicWrite(keys, bytes);
        return next;
    }

    static void validateTrust(List<X509Certificate> chain) throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        Set<TrustAnchor> roots = new HashSet<>();
        for (TrustManager manager : factory.getTrustManagers()) if (manager instanceof X509TrustManager)
            for (X509Certificate root : ((X509TrustManager) manager).getAcceptedIssuers())
                roots.add(new TrustAnchor(root, null));
        List<X509Certificate> path = new ArrayList<>(chain);
        if (path.size() > 1) for (TrustAnchor root : roots) if (root.getTrustedCert()
            .equals(path.get(path.size() - 1))) {
                path.remove(path.size() - 1);
                break;
            }
        PKIXParameters parameters = new PKIXParameters(roots);
        parameters.setRevocationEnabled(false);
        CertPathValidator.getInstance("PKIX")
            .validate(
                CertificateFactory.getInstance("X.509")
                    .generateCertPath(path),
                parameters);
    }

    static boolean matches(X509Certificate certificate, String domain) throws Exception {
        Collection<List<?>> names = certificate.getSubjectAlternativeNames();
        if (names != null) for (List<?> name : names) if (Integer.valueOf(2)
            .equals(name.get(0))
            && domain.equalsIgnoreCase(
                name.get(1)
                    .toString()))
            return true;
        return false;
    }

    static long fallbackRenewal(X509Certificate certificate) {
        long start = certificate.getNotBefore()
            .getTime();
        long end = certificate.getNotAfter()
            .getTime();
        long lifetime = end - start;
        return end - lifetime / (lifetime < 10L * 24 * 60 * 60 * 1000 ? 2 : 3);
    }

    void close() {
        Arrays.fill(password, '\0');
    }
}
