package dev.gtnh.portprobe.cert;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.portprobe.ProbeSettings;

/** ACME v2 RSA account, DNS-01, POST-as-GET and RFC 9773 renewal information. */
final class AcmeClient {

    interface Waiter {

        void sleep(long milliseconds) throws InterruptedException;
    }

    private final CertificateHttp.Transport http;
    private final KeyPair accountKey;
    private final JsonObject directory;
    private final Path orderFile;
    private final Waiter waiter;
    private String nonce = "";
    private String account = "";

    AcmeClient(CertificateHttp.Transport http, String directoryUrl, KeyPair accountKey, Path orderFile, Waiter waiter)
        throws Exception {
        this.http = http;
        this.accountKey = accountKey;
        this.orderFile = orderFile;
        this.waiter = waiter;
        CertificateHttp.Response response = http.request("GET", directoryUrl, "", null);
        requireSuccess(response);
        directory = response.json();
    }

    private void requireSuccess(CertificateHttp.Response response) throws Exception {
        if (response.status >= 200 && response.status < 300) return;
        String type = "http_" + response.status;
        try {
            String problem = CertificateHttp.text(response.json(), "type");
            if (!problem.isEmpty()) type = problem.substring(problem.lastIndexOf(':') + 1);
        } catch (IOException ignored) {}
        throw new CertificateHttp.Failure("acme:" + type, response.retryAt());
    }

    private CertificateHttp.Response signed(String url, JsonObject payload, boolean useJwk) throws Exception {
        for (int attempt = 0; attempt < 3; attempt++) {
            if (Thread.currentThread()
                .isInterrupted()) throw new InterruptedException();
            if (nonce.isEmpty()) {
                CertificateHttp.Response fresh = http
                    .request("HEAD", CertificateHttp.text(directory, "newNonce"), "", null);
                requireSuccess(fresh);
                nonce = fresh.header("Replay-Nonce");
            }
            if (nonce.isEmpty()) throw new IOException("missing_acme_nonce");
            JsonObject protectedHeader = new JsonObject();
            protectedHeader.addProperty("alg", "RS256");
            protectedHeader.addProperty("nonce", nonce);
            protectedHeader.addProperty("url", url);
            if (useJwk) protectedHeader.add("jwk", CertificateKeys.jwk(accountKey));
            else protectedHeader.addProperty("kid", account);
            nonce = "";
            String header = CertificateKeys.base64(
                protectedHeader.toString()
                    .getBytes(StandardCharsets.UTF_8));
            String content = payload == null ? ""
                : CertificateKeys.base64(
                    payload.toString()
                        .getBytes(StandardCharsets.UTF_8));
            JsonObject jws = new JsonObject();
            jws.addProperty("protected", header);
            jws.addProperty("payload", content);
            jws.addProperty(
                "signature",
                CertificateKeys.base64(
                    CertificateKeys.sign(accountKey, (header + "." + content).getBytes(StandardCharsets.US_ASCII))));
            CertificateHttp.Response response = http.request(
                "POST",
                url,
                "application/jose+json",
                jws.toString()
                    .getBytes(StandardCharsets.UTF_8));
            nonce = response.header("Replay-Nonce");
            if (response.status == 400 && CertificateHttp.text(response.json(), "type")
                .endsWith(":badNonce")) continue;
            requireSuccess(response);
            return response;
        }
        throw new IOException("acme_bad_nonce_limit");
    }

    private void register(String email) throws Exception {
        JsonObject request = new JsonObject();
        request.addProperty("termsOfServiceAgreed", true);
        if (!email.isEmpty()) {
            JsonArray contact = new JsonArray();
            contact.add(new com.google.gson.JsonPrimitive("mailto:" + email));
            request.add("contact", contact);
        }
        CertificateHttp.Response response = signed(CertificateHttp.text(directory, "newAccount"), request, true);
        account = response.header("Location");
        if (account.isEmpty()) throw new IOException("missing_acme_account_url");
    }

    private void pause(CertificateHttp.Response response, long deadline) throws Exception {
        long milliseconds = Math.max(2000, response.retryAt() - System.currentTimeMillis());
        if (System.currentTimeMillis() + milliseconds > deadline)
            throw new CertificateHttp.Failure("acme_poll_deadline", response.retryAt());
        waiter.sleep(milliseconds);
    }

    private JsonObject poll(String url, String desired, long deadline) throws Exception {
        while (System.currentTimeMillis() < deadline) {
            CertificateHttp.Response response = signed(url, null, false);
            JsonObject object = response.json();
            String status = CertificateHttp.text(object, "status");
            if (desired.equals(status) || ("ready".equals(desired) && "valid".equals(status))) return object;
            if (!status.equals("pending") && !status.equals("processing") && !status.equals("ready"))
                throw new IOException("acme_resource_" + status);
            pause(response, deadline);
        }
        throw new IOException("acme_validation_timeout");
    }

    List<X509Certificate> issue(String domain, String zone, String email, KeyPair certificateKey, AliDns dns,
        DnsPropagation.Resolver resolver, X509Certificate previous) throws Exception {
        register(email);
        String orderUrl = "";
        JsonObject order = null;
        if (Files.exists(orderFile)) {
            JsonObject saved = new JsonParser().parse(new String(Files.readAllBytes(orderFile), StandardCharsets.UTF_8))
                .getAsJsonObject();
            orderUrl = CertificateHttp.text(saved, "url");
            try {
                order = signed(orderUrl, null, false).json();
            } catch (CertificateHttp.Failure error) {
                if (!error.getMessage()
                    .equals("acme:http_404")
                    && !error.getMessage()
                        .equals("acme:malformed"))
                    throw error;
            }
            if (order != null && ("invalid".equals(CertificateHttp.text(order, "status"))
                || (order.has("expires") && Instant.parse(CertificateHttp.text(order, "expires"))
                    .isBefore(Instant.now()))))
                order = null;
        }
        if (order == null) {
            JsonObject request = new JsonObject();
            JsonArray identifiers = new JsonArray();
            JsonObject identifier = new JsonObject();
            identifier.addProperty("type", "dns");
            identifier.addProperty("value", domain);
            identifiers.add(identifier);
            request.add("identifiers", identifiers);
            String replaces = previous == null ? "" : renewalId(previous);
            if (directory.has("renewalInfo") && !replaces.isEmpty()) request.addProperty("replaces", replaces);
            CertificateHttp.Response response = signed(CertificateHttp.text(directory, "newOrder"), request, false);
            orderUrl = response.header("Location");
            if (orderUrl.isEmpty()) throw new IOException("missing_acme_order_url");
            order = response.json();
            JsonObject saved = new JsonObject();
            saved.addProperty("url", orderUrl);
            CertificateKeys.atomicWrite(
                orderFile,
                saved.toString()
                    .getBytes(StandardCharsets.UTF_8));
        }
        long deadline = System.currentTimeMillis() + 20 * 60 * 1000L;
        if (!"valid".equals(CertificateHttp.text(order, "status"))) {
            for (JsonElement element : order.getAsJsonArray("authorizations")) {
                String authorizationUrl = element.getAsString();
                JsonObject authorization = signed(authorizationUrl, null, false).json();
                JsonObject identifier = authorization.getAsJsonObject("identifier");
                if (!"dns".equals(CertificateHttp.text(identifier, "type"))
                    || !domain.equals(CertificateHttp.text(identifier, "value"))
                    || authorization.has("wildcard")) throw new IOException("unexpected_acme_identifier");
                if ("valid".equals(CertificateHttp.text(authorization, "status"))) continue;
                JsonObject challenge = null;
                for (JsonElement candidate : authorization.getAsJsonArray("challenges"))
                    if ("dns-01".equals(CertificateHttp.text(candidate.getAsJsonObject(), "type")))
                        challenge = candidate.getAsJsonObject();
                if (challenge == null) throw new IOException("dns01_challenge_unavailable");
                String token = CertificateHttp.text(challenge, "token");
                if (!token.matches("[A-Za-z0-9_-]{1,512}")) throw new IOException("invalid_acme_token");
                String thumbprint = CertificateKeys.base64(
                    CertificateKeys.hash(
                        CertificateKeys.jwk(accountKey)
                            .toString()
                            .getBytes(StandardCharsets.UTF_8)));
                String value = CertificateKeys
                    .base64(CertificateKeys.hash((token + "." + thumbprint).getBytes(StandardCharsets.US_ASCII)));
                String name = "_acme-challenge." + domain;
                dns.present(zone, name, value);
                ProbeSettings.LOG.info("ACME TXT record prepared for {}; waiting for DNS propagation.", domain);
                long propagationDeadline = Math.min(deadline, System.currentTimeMillis() + 15 * 60 * 1000L);
                while (!resolver.ready(zone, name, value)) {
                    if (System.currentTimeMillis() >= propagationDeadline)
                        throw new IOException("dns_propagation_timeout");
                    waiter.sleep(15000);
                }
                ProbeSettings.LOG.info("ACME TXT propagation check passed for {}; requesting CA validation.", domain);
                signed(CertificateHttp.text(challenge, "url"), new JsonObject(), false);
                poll(authorizationUrl, "valid", deadline);
                ProbeSettings.LOG.info("ACME DNS-01 validation succeeded for {}; requesting certificate.", domain);
                dns.cleanup();
            }
            order = poll(orderUrl, "ready", deadline);
            if (!"valid".equals(CertificateHttp.text(order, "status"))) {
                JsonObject request = new JsonObject();
                request.addProperty("csr", CertificateKeys.base64(CertificateKeys.csr(certificateKey, domain)));
                signed(CertificateHttp.text(order, "finalize"), request, false);
                order = poll(orderUrl, "valid", deadline);
            }
        }
        CertificateHttp.Response response = signed(CertificateHttp.text(order, "certificate"), null, false);
        List<X509Certificate> chain = new ArrayList<>();
        for (java.security.cert.Certificate certificate : CertificateFactory.getInstance("X.509")
            .generateCertificates(new ByteArrayInputStream(response.body))) chain.add((X509Certificate) certificate);
        if (chain.isEmpty() || chain.size() > 10) throw new IOException("invalid_certificate_chain_size");
        return chain;
    }

    long renewalTime(X509Certificate certificate) throws Exception {
        String id = renewalId(certificate);
        if (!directory.has("renewalInfo") || id.isEmpty()) return Long.MAX_VALUE;
        String url = CertificateHttp.text(directory, "renewalInfo")
            .replaceAll("/+$", "") + "/"
            + id;
        CertificateHttp.Response response = http.request("GET", url, "", null);
        requireSuccess(response);
        JsonObject window = response.json()
            .getAsJsonObject("suggestedWindow");
        long start = Instant.parse(CertificateHttp.text(window, "start"))
            .toEpochMilli();
        long end = Instant.parse(CertificateHttp.text(window, "end"))
            .toEpochMilli();
        if (end <= start) throw new IOException("invalid_ari_window");
        // Stable random distribution across the suggested window, also across restarts.
        byte[] seed = CertificateKeys.hash(certificate.getEncoded());
        long random = 0;
        for (int i = 0; i < 7; i++) random = (random << 8) | (seed[i] & 255L);
        return start + random % (end - start);
    }

    static String renewalId(X509Certificate certificate) throws Exception {
        byte[] extension = certificate.getExtensionValue("2.5.29.35");
        if (extension == null) return "";
        byte[] sequence = CertificateKeys
            .value(CertificateKeys.value(extension, new int[] { 0 }, 4), new int[] { 0 }, 0x30);
        int[] offset = { 0 };
        while (offset[0] < sequence.length) {
            int tag = sequence[offset[0]] & 255;
            byte[] value = CertificateKeys.value(sequence, offset, tag);
            // ARI uses DER INTEGER contents, INCLUDING a leading zero for a positive serial.
            if (tag == 0x80) return CertificateKeys.base64(value) + "."
                + CertificateKeys.base64(
                    certificate.getSerialNumber()
                        .toByteArray());
        }
        return "";
    }
}
