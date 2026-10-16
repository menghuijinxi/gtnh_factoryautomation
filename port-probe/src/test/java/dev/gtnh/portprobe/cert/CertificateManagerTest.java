package dev.gtnh.portprobe.cert;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.RSAPublicKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;

import org.junit.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.portprobe.ProbeHooks;
import dev.gtnh.portprobe.ProbeTls;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;

public class CertificateManagerTest {

    private static final String DOMAIN = "ae.example.com";
    private static final String BASE = "https://acme.test/";

    private static final class Authority implements AutoCloseable, CertificateHttp.Transport {

        final Path directory = Files.createTempDirectory("singleport-acme-test-");
        final Path ca = directory.resolve("ca.p12");
        final Path pem = directory.resolve("ca.pem");
        final Map<String, String> records = new HashMap<>();
        int orders;
        int registrations;
        int additions;
        int deletions;
        int nonces;
        int dohQueries;
        boolean expiredNonce = true;
        boolean failCreationResponse;
        boolean badCertificate;
        boolean rateLimited;
        boolean renewNow;
        boolean validated;
        String expectedNonce;
        byte[] chain;
        java.security.PublicKey accountKey;

        Authority() throws Exception {
            records.put("unrelated-txt", "someone-elses-validation");
            keytool(
                "-genkeypair",
                "-alias",
                "ca",
                "-keyalg",
                "RSA",
                "-keysize",
                "2048",
                "-dname",
                "CN=Test CA",
                "-ext",
                "BC=ca:true",
                "-validity",
                "90",
                "-storetype",
                "PKCS12",
                "-keystore",
                ca.toString(),
                "-storepass",
                "test-only",
                "-keypass",
                "test-only",
                "-noprompt");
            keytool(
                "-exportcert",
                "-rfc",
                "-alias",
                "ca",
                "-keystore",
                ca.toString(),
                "-storepass",
                "test-only",
                "-file",
                pem.toString());
        }

        private void keytool(String... arguments) throws Exception {
            Path tool = Paths.get(System.getProperty("java.home"), "bin", "keytool.exe");
            if (!Files.exists(tool)) tool = tool.resolveSibling("keytool");
            List<String> command = new ArrayList<>();
            command.add(tool.toString());
            command.addAll(Arrays.asList(arguments));
            Path log = directory.resolve("keytool.log");
            Process process = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("keytool_test_timeout");
            }
            assertEquals(new String(Files.readAllBytes(log), StandardCharsets.UTF_8), 0, process.exitValue());
        }

        private CertificateHttp.Response reply(int status, String body, boolean signed) {
            Map<String, List<String>> headers = new HashMap<>();
            if (signed) {
                expectedNonce = "nonce-" + ++nonces;
                headers.put("Replay-Nonce", Collections.singletonList(expectedNonce));
            }
            if (body.contains("account-created")) headers.put("Location", Collections.singletonList(BASE + "account"));
            if (body.contains("new-order")) headers.put("Location", Collections.singletonList(BASE + "order"));
            return new CertificateHttp.Response(status, body.getBytes(StandardCharsets.UTF_8), headers);
        }

        private JsonObject verifyJws(String url, byte[] bytes) throws Exception {
            JsonObject envelope = new JsonParser().parse(new String(bytes, StandardCharsets.UTF_8))
                .getAsJsonObject();
            String header = CertificateHttp.text(envelope, "protected");
            String content = CertificateHttp.text(envelope, "payload");
            JsonObject protectedHeader = new JsonParser().parse(
                new String(
                    Base64.getUrlDecoder()
                        .decode(header),
                    StandardCharsets.UTF_8))
                .getAsJsonObject();
            assertEquals(url, CertificateHttp.text(protectedHeader, "url"));
            assertEquals(expectedNonce, CertificateHttp.text(protectedHeader, "nonce"));
            assertEquals("RS256", CertificateHttp.text(protectedHeader, "alg"));
            if (protectedHeader.has("jwk")) {
                JsonObject jwk = protectedHeader.getAsJsonObject("jwk");
                accountKey = KeyFactory.getInstance("RSA")
                    .generatePublic(
                        new RSAPublicKeySpec(
                            new java.math.BigInteger(
                                1,
                                Base64.getUrlDecoder()
                                    .decode(CertificateHttp.text(jwk, "n"))),
                            new java.math.BigInteger(
                                1,
                                Base64.getUrlDecoder()
                                    .decode(CertificateHttp.text(jwk, "e")))));
            } else assertEquals(BASE + "account", CertificateHttp.text(protectedHeader, "kid"));
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initVerify(accountKey);
            signature.update((header + "." + content).getBytes(StandardCharsets.US_ASCII));
            assertTrue(
                signature.verify(
                    Base64.getUrlDecoder()
                        .decode(CertificateHttp.text(envelope, "signature"))));
            return content.isEmpty() ? null
                : new JsonParser().parse(
                    new String(
                        Base64.getUrlDecoder()
                            .decode(content),
                        StandardCharsets.UTF_8))
                    .getAsJsonObject();
        }

        @Override
        public CertificateHttp.Response request(String method, String url, String contentType, byte[] body)
            throws Exception {
            if (url.startsWith(DnsPropagation.DOH + "?")) {
                assertEquals(DnsPropagation.DOH + "?name=_acme-challenge." + DOMAIN + "&type=16", url);
                assertEquals("GET", method);
                assertEquals("application/dns-json", contentType);
                assertNull(body);
                dohQueries++;
                return reply(
                    200,
                    "{\"Status\":0,\"TC\":false,\"Answer\":[{\"name\":\"_acme-challenge." + DOMAIN
                        + ".\",\"type\":16,\"data\":\""
                        + records.get("ours")
                        + "\"}]}",
                    false);
            }
            if (url.equals("https://alidns.aliyuncs.com/")) {
                assertEquals("POST", method);
                Map<String, String> fields = new HashMap<>();
                for (String field : new String(body, StandardCharsets.UTF_8).split("&")) {
                    String[] parts = field.split("=", 2);
                    fields.put(URLDecoder.decode(parts[0], "UTF-8"), URLDecoder.decode(parts[1], "UTF-8"));
                }
                String signature = fields.remove("Signature");
                assertEquals(AliDns.signature(fields, "test-secret"), signature);
                assertEquals("test-id", fields.get("AccessKeyId"));
                if (fields.get("Action")
                    .equals("DescribeSubDomainRecords")) {
                    assertEquals(
                        "Use the configured managed zone for domain-scoped RAM authorization",
                        "example.com",
                        fields.get("DomainName"));
                    assertEquals("_acme-challenge." + DOMAIN, fields.get("SubDomain"));
                    int pageSize = Integer.parseInt(fields.get("PageSize"));
                    assertTrue("Alibaba API permits at most 100 records per page", pageSize > 0 && pageSize <= 100);
                    StringBuilder json = new StringBuilder("{\"DomainRecords\":{\"Record\":[");
                    for (Map.Entry<String, String> record : records.entrySet()) {
                        if (json.charAt(json.length() - 1) != '[') json.append(',');
                        json.append("{\"RecordId\":\"")
                            .append(record.getKey())
                            .append("\",\"Type\":\"TXT\",\"Value\":\"")
                            .append(record.getValue())
                            .append("\"}");
                    }
                    return reply(
                        200,
                        json.append("]}}")
                            .toString(),
                        false);
                }
                if (fields.get("Action")
                    .equals("AddDomainRecord")) {
                    assertEquals("example.com", fields.get("DomainName"));
                    assertEquals("_acme-challenge.ae", fields.get("RR"));
                    records.put("ours", fields.get("Value"));
                    additions++;
                    if (failCreationResponse) {
                        failCreationResponse = false;
                        throw new IOException("lost_dns_response");
                    }
                    return reply(200, "{\"RecordId\":\"ours\"}", false);
                }
                assertEquals("DeleteDomainRecord", fields.get("Action"));
                assertEquals("ours", fields.get("RecordId"));
                assertNotNull(records.remove("ours"));
                deletions++;
                return reply(200, "{\"RecordId\":\"ours\"}", false);
            }
            if (url.equals(CertificateManager.STAGING)) return reply(
                200,
                "{\"newNonce\":\"" + BASE
                    + "nonce\",\"newAccount\":\""
                    + BASE
                    + "account-new\",\"newOrder\":\""
                    + BASE
                    + "new\",\"renewalInfo\":\""
                    + BASE
                    + "renewal\"}",
                false);
            if (url.startsWith(BASE + "renewal/")) {
                String start = renewNow ? "2000-01-01T00:00:00Z" : "2090-01-01T00:00:00Z";
                String end = renewNow ? "2000-01-02T00:00:00Z" : "2090-01-02T00:00:00Z";
                return reply(200, "{\"suggestedWindow\":{\"start\":\"" + start + "\",\"end\":\"" + end + "\"}}", false);
            }
            if (url.equals(BASE + "nonce")) {
                assertEquals("HEAD", method);
                return reply(200, "", true);
            }
            assertEquals("POST", method);
            assertEquals("application/jose+json", contentType);
            JsonObject payload = verifyJws(url, body);
            if (expiredNonce) {
                expiredNonce = false;
                return reply(400, "{\"type\":\"urn:ietf:params:acme:error:badNonce\"}", true);
            }
            if (url.equals(BASE + "account-new")) {
                registrations++;
                assertTrue(
                    payload.get("termsOfServiceAgreed")
                        .getAsBoolean());
                return reply(200, "{\"test\":\"account-created\"}", true);
            }
            if (url.equals(BASE + "new")) {
                if (rateLimited) {
                    CertificateHttp.Response response = reply(
                        429,
                        "{\"type\":\"urn:ietf:params:acme:error:rateLimited\"}",
                        true);
                    response.headers.put("Retry-After", Collections.singletonList("7200"));
                    return response;
                }
                orders++;
                validated = false;
                chain = null;
                return reply(
                    201,
                    "{\"test\":\"new-order\",\"status\":\"pending\",\"authorizations\":[\"" + BASE
                        + "auth\"],\"finalize\":\""
                        + BASE
                        + "finalize\"}",
                    true);
            }
            if (url.equals(BASE + "auth")) return reply(
                200,
                "{\"status\":\"" + (validated ? "valid" : "pending")
                    + "\",\"identifier\":{\"type\":\"dns\",\"value\":\""
                    + DOMAIN
                    + "\"},\"challenges\":[{\"type\":\"dns-01\",\"token\":\"unique-token-"
                    + orders
                    + "\",\"url\":\""
                    + BASE
                    + "challenge\"}]}",
                true);
            if (url.equals(BASE + "challenge")) {
                assertNotNull(records.get("ours"));
                validated = true;
                return reply(200, "{\"status\":\"valid\"}", true);
            }
            if (url.equals(BASE + "order")) return reply(
                200,
                "{\"status\":\"" + (chain == null ? "ready" : "valid")
                    + "\",\"authorizations\":[\""
                    + BASE
                    + "auth\"],\"finalize\":\""
                    + BASE
                    + "finalize\",\"certificate\":\""
                    + BASE
                    + "cert\"}",
                true);
            if (url.equals(BASE + "finalize")) {
                Path csr = directory.resolve("request.der");
                byte[] der = Base64.getUrlDecoder()
                    .decode(CertificateHttp.text(payload, "csr"));
                String requestPem = "-----BEGIN CERTIFICATE REQUEST-----\n"
                    + Base64.getMimeEncoder(64, new byte[] { '\n' })
                        .encodeToString(der)
                    + "\n-----END CERTIFICATE REQUEST-----\n";
                Files.write(csr, requestPem.getBytes(StandardCharsets.US_ASCII));
                Path issued = directory.resolve("issued.pem");
                // The JDK independently parses and verifies our CSR, and issues a matching SAN certificate.
                keytool(
                    "-gencert",
                    "-rfc",
                    "-alias",
                    "ca",
                    "-keystore",
                    ca.toString(),
                    "-storepass",
                    "test-only",
                    "-infile",
                    csr.toString(),
                    "-outfile",
                    issued.toString(),
                    "-validity",
                    "30",
                    "-ext",
                    "EKU=serverAuth",
                    "-ext",
                    "SAN=dns:" + (badCertificate ? "wrong.example.com" : DOMAIN));
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                output.write(Files.readAllBytes(issued));
                output.write(Files.readAllBytes(pem));
                chain = output.toByteArray();
                return reply(200, "{\"status\":\"processing\"}", true);
            }
            assertEquals(BASE + "cert", url);
            assertNull(payload); // Certificate download is POST-as-GET with an empty payload.
            return new CertificateHttp.Response(200, chain, reply(200, "", true).headers);
        }

        @Override
        public void close() throws Exception {
            ProbeTls.clear();
            try (java.util.stream.Stream<Path> paths = Files.walk(directory)) {
                for (Path path : (Iterable<Path>) paths.sorted(java.util.Comparator.reverseOrder())::iterator)
                    Files.delete(path);
            }
        }
    }

    private static CertificateManager manager(Authority authority) throws Exception {
        return new CertificateManager(
            new CertificateManager.Options(DOMAIN, "example.com", "test-id", "test-secret", "", true, true),
            authority.directory,
            authority,
            (zone, name, value) -> {
                assertEquals("_acme-challenge." + DOMAIN, name);
                assertEquals(authority.records.get("ours"), value);
                return true;
            },
            milliseconds -> {});
    }

    private static final class Endpoint implements AutoCloseable {

        final NioEventLoopGroup group = new NioEventLoopGroup(1);
        final Channel listener;
        final SSLContext trust;
        final int port;

        Endpoint(Authority authority) throws Exception {
            KeyStore keys = KeyStore.getInstance("PKCS12");
            keys.load(null, null);
            try (java.io.InputStream input = Files.newInputStream(authority.pem)) {
                keys.setCertificateEntry(
                    "test-root",
                    CertificateFactory.getInstance("X.509")
                        .generateCertificate(input));
            }
            TrustManagerFactory managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            managers.init(keys);
            trust = SSLContext.getInstance("TLS");
            trust.init(null, managers.getTrustManagers(), null);
            listener = new ServerBootstrap().group(group)
                .channel(NioServerSocketChannel.class)
                .childHandler(ProbeHooks.wrap(new ChannelInitializer<Channel>() {

                    @Override
                    protected void initChannel(Channel channel) {
                        channel.close();
                    }
                }))
                .bind("127.0.0.1", 0)
                .sync()
                .channel();
            port = ((InetSocketAddress) listener.localAddress()).getPort();
        }

        SSLSocket connect() throws Exception {
            Socket tcp = new Socket();
            tcp.connect(new InetSocketAddress("127.0.0.1", port), 3000);
            SSLSocket socket = (SSLSocket) trust.getSocketFactory()
                .createSocket(tcp, DOMAIN, port, true);
            socket.setSoTimeout(3000);
            SSLParameters parameters = socket.getSSLParameters();
            parameters.setEndpointIdentificationAlgorithm("HTTPS");
            socket.setSSLParameters(parameters);
            socket.startHandshake();
            return socket;
        }

        String get(SSLSocket socket) throws Exception {
            socket.getOutputStream()
                .write(
                    ("GET /api/v1/status HTTP/1.1\r\nConnection: close\r\nHost: " + DOMAIN + "\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[2048];
            for (int size; (size = socket.getInputStream()
                .read(buffer)) != -1;) output.write(buffer, 0, size);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }

        @Override
        public void close() throws Exception {
            listener.close()
                .sync();
            group.shutdownGracefully(0, 5, TimeUnit.SECONDS)
                .sync();
        }
    }

    @Test
    public void completesCaValidationWhenDirectDnsIsBlockedAndHttpsFallbackSeesTxt() throws Exception {
        try (Authority authority = new Authority();
            CertificateManager manager = new CertificateManager(
                new CertificateManager.Options(DOMAIN, "example.com", "test-id", "test-secret", "", true, true),
                authority.directory,
                authority,
                DnsPropagation.withHttpsFallback(
                    (zone, name, value) -> { throw new IOException("dns_lookup_CommunicationException"); },
                    authority),
                milliseconds -> {})) {
            manager.check();
            assertEquals("staging_ready", CertificateManager.state);
            assertEquals(1, authority.dohQueries);
            assertTrue("The fallback must still request the CA's own DNS-01 validation", authority.validated);
            assertTrue(ProbeTls.available());
            assertEquals(
                DOMAIN,
                manager.store.existing(false)
                    .getSubjectAlternativeNames()
                    .iterator()
                    .next()
                    .get(1));
            assertEquals(1, authority.deletions);
            assertTrue(authority.records.containsKey("unrelated-txt"));
            assertEquals(1, authority.records.size());
        }
    }

    @Test
    public void hotReplacementPreservesEstablishedTlsAndRestoresFromDiskOnRestart() throws Exception {
        try (Authority authority = new Authority(); CertificateManager manager = manager(authority)) {
            manager.check();
            X509Certificate first = manager.store.existing(false);
            try (Endpoint endpoint = new Endpoint(authority); SSLSocket established = endpoint.connect()) {
                assertEquals(
                    first,
                    established.getSession()
                        .getPeerCertificates()[0]);
                authority.renewNow = true;
                manager.check();
                X509Certificate next = manager.store.existing(false);
                assertNotEquals(first.getSerialNumber(), next.getSerialNumber());
                assertEquals(
                    first,
                    established.getSession()
                        .getPeerCertificates()[0]);
                try (SSLSocket renewed = endpoint.connect()) {
                    assertEquals(
                        next,
                        renewed.getSession()
                            .getPeerCertificates()[0]);
                    assertTrue(
                        endpoint.get(renewed)
                            .contains("\"transport\":\"https\""));
                }
                assertTrue(
                    endpoint.get(established)
                        .contains("HTTP/1.1 200 OK"));
                ProbeTls.clear();
                authority.renewNow = false;
                int orders = authority.orders;
                try (CertificateManager restarted = manager(authority); SSLSocket restored = endpoint.connect()) {
                    assertEquals(
                        next,
                        restored.getSession()
                            .getPeerCertificates()[0]);
                    restarted.check();
                    assertEquals(
                        "Restart reuses disk certificate without issuing another order",
                        orders,
                        authority.orders);
                }
            }
        }
    }

    @Test
    public void issuesLoadsRestoresAndRenewsWithoutReplacingGoodCertificateOnFailure() throws Exception {
        try (Authority authority = new Authority(); CertificateManager manager = manager(authority)) {
            manager.check();
            assertEquals("staging_ready", CertificateManager.state);
            assertTrue(ProbeTls.available());
            assertEquals(1, authority.orders);
            assertEquals(1, authority.additions);
            assertEquals(1, authority.records.size());
            assertTrue(authority.records.containsKey("unrelated-txt"));
            assertFalse(Files.exists(manager.store.directory.resolve("dns-record.json")));
            assertFalse(Files.exists(manager.store.directory.resolve("order.json")));
            byte[] before = Files.readAllBytes(manager.store.keys);
            byte[] accountKey = Files.readAllBytes(manager.store.directory.resolve("account-key.pk8"));
            manager.check();
            assertEquals("No order is created on an ordinary periodic check", 1, authority.orders);
            assertArrayEquals(before, Files.readAllBytes(manager.store.keys));
            authority.renewNow = true;
            authority.badCertificate = true;
            manager.check();
            assertEquals("retry_pending", CertificateManager.state);
            assertTrue(ProbeTls.available());
            assertArrayEquals(
                "A certificate for the wrong domain must not replace the disk keystore",
                before,
                Files.readAllBytes(manager.store.keys));
            assertArrayEquals(accountKey, Files.readAllBytes(manager.store.directory.resolve("account-key.pk8")));
            // Retry the saved order, with a corrected certificate, rather than create another order.
            X509Certificate old = manager.store.existing(false);
            KeyPair pair = CertificateKeys.persistent(manager.store.directory.resolve("certificate-key.pk8"));
            authority.badCertificate = false;
            Files.delete(manager.store.directory.resolve("order.json"));
            manager.check();
            assertEquals("staging_ready", CertificateManager.state);
            assertEquals(
                pair.getPublic(),
                manager.store.existing(false)
                    .getPublicKey());
            assertNotEquals(
                old.getSerialNumber(),
                manager.store.existing(false)
                    .getSerialNumber());
            assertFalse(Arrays.equals(before, Files.readAllBytes(manager.store.keys)));
            assertEquals(1, authority.records.size());
        }
    }

    @Test
    public void recoversDnsRecordWhenCreationSucceededButResponseWasLost() throws Exception {
        try (Authority authority = new Authority(); CertificateManager manager = manager(authority)) {
            authority.failCreationResponse = true;
            manager.check();
            assertEquals("retry_pending", CertificateManager.state);
            assertEquals(1, authority.records.size());
            assertTrue(authority.records.containsKey("unrelated-txt"));
            assertFalse(Files.exists(manager.store.directory.resolve("dns-record.json")));
            assertTrue(Files.exists(manager.store.directory.resolve("order.json")));
            manager.check();
            assertEquals("staging_ready", CertificateManager.state);
            assertEquals("Resume the existing order after a network failure", 1, authority.orders);
        }
    }

    @Test
    public void honoursRateLimitAndDoesNotStartWithMissingCredentials() throws Exception {
        try (Authority authority = new Authority(); CertificateManager manager = manager(authority)) {
            authority.rateLimited = true;
            assertTrue(manager.check() >= 7190000);
            assertEquals(0, authority.additions);
            assertFalse(ProbeTls.available());
            try (CertificateManager missing = new CertificateManager(
                new CertificateManager.Options(DOMAIN, "example.com", "", "", "", true, true),
                authority.directory,
                (method, url, type, body) -> {
                    throw new AssertionError("Missing credentials must not make network calls");
                },
                (zone, name, value) -> false,
                Thread::sleep)) {
                missing.check();
                assertEquals("configuration_required", CertificateManager.state);
            }
        }
    }

    @Test
    public void validatesHostnameAndRejectsHttpEndpoints() throws Exception {
        try {
            new CertificateManager.Options("ae.attacker.com", "example.com", "", "", "", false, true);
            fail("A hostname outside the configured DNS zone was accepted");
        } catch (IllegalArgumentException expected) {}
        try {
            CertificateHttp.HTTPS.request("GET", "http://localhost/", "", null);
            fail("Plaintext ACME connection was accepted");
        } catch (IOException expected) {
            assertEquals("certificate_endpoint_requires_https", expected.getMessage());
        }
        assertEquals("a%20b%2A~", AliDns.encode("a b*~"));
    }
}
