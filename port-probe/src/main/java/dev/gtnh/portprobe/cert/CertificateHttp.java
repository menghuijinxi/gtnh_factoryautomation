package dev.gtnh.portprobe.cert;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Bounded outbound HTTPS, using the JVM's normal certificate and hostname checks. */
final class CertificateHttp {

    interface Transport {

        Response request(String method, String url, String contentType, byte[] body) throws Exception;
    }

    static final class Response {

        final int status;
        final byte[] body;
        final Map<String, List<String>> headers;

        Response(int status, byte[] body, Map<String, List<String>> headers) {
            this.status = status;
            this.body = body;
            this.headers = headers;
        }

        String header(String name) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) if (entry.getKey() != null
                && entry.getKey()
                    .equalsIgnoreCase(name)
                && !entry.getValue()
                    .isEmpty())
                return entry.getValue()
                    .get(0);
            return "";
        }

        JsonObject json() throws IOException {
            try {
                return new JsonParser().parse(new String(body, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            } catch (RuntimeException error) {
                throw new IOException("invalid_json_response");
            }
        }

        long retryAt() {
            String value = header("Retry-After");
            try {
                return Instant.now()
                    .plusSeconds(Long.parseLong(value))
                    .toEpochMilli();
            } catch (RuntimeException ignored) {
                try {
                    return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toInstant()
                        .toEpochMilli();
                } catch (RuntimeException invalid) {
                    return 0;
                }
            }
        }
    }

    static final class Failure extends IOException {

        final long retryAt;

        Failure(String code, long retryAt) {
            super(code.matches("[A-Za-z0-9_.:-]{1,160}") ? code : "certificate_service_error");
            this.retryAt = retryAt;
        }
    }

    static final Transport HTTPS = (method, url, contentType, body) -> {
        URI uri = URI.create(url);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null)
            throw new IOException("certificate_endpoint_requires_https");
        HttpURLConnection connection = (HttpURLConnection) uri.toURL()
            .openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(20000);
        connection.setRequestMethod(method);
        connection.setRequestProperty("User-Agent", "SinglePortHttpProbe-ACME/0.4.4");
        connection.setRequestProperty(
            "Accept",
            "application/dns-json".equals(contentType) ? contentType
                : "application/json, application/pem-certificate-chain");
        try {
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", contentType);
                connection.setFixedLengthStreamingMode(body.length);
                try (java.io.OutputStream output = connection.getOutputStream()) {
                    output.write(body);
                }
            }
            int status = connection.getResponseCode();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (stream != null) try (InputStream input = stream) {
                byte[] buffer = new byte[4096];
                for (int size; (size = input.read(buffer)) != -1;) {
                    if (Thread.currentThread()
                        .isInterrupted()) throw new InterruptedException();
                    if (bytes.size() + size > 1024 * 1024) throw new IOException("certificate_response_too_large");
                    bytes.write(buffer, 0, size);
                }
            }
            return new Response(status, bytes.toByteArray(), connection.getHeaderFields());
        } finally {
            connection.disconnect();
        }
    };

    static Response jsonResponse(int status, String json) {
        return new Response(status, json.getBytes(StandardCharsets.UTF_8), Collections.emptyMap());
    }

    static String text(JsonObject object, String name) {
        return object.has(name) && !object.get(name)
            .isJsonNull() ? object.get(name)
                .getAsString() : "";
    }

    private CertificateHttp() {}
}
