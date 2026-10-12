package dev.gtnh.portprobe.cert;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.portprobe.ProbeSettings;

/** Alibaba DNS RPC 2015-01-09. Never changes the user's CNAME or deletes a whole RR set. */
final class AliDns {

    private final String zone;
    private final String id;
    private final String secret;
    private final CertificateHttp.Transport http;
    private final Path journal;

    AliDns(String zone, String id, String secret, CertificateHttp.Transport http, Path journal) {
        this.zone = zone;
        this.id = id;
        this.secret = secret;
        this.http = http;
        this.journal = journal;
    }

    static String encode(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8")
            .replace("+", "%20")
            .replace("*", "%2A")
            .replace("%7E", "~");
    }

    static String query(Map<String, String> parameters) throws Exception {
        StringBuilder result = new StringBuilder();
        for (Map.Entry<String, String> entry : new TreeMap<>(parameters).entrySet()) {
            if (result.length() > 0) result.append('&');
            result.append(encode(entry.getKey()))
                .append('=')
                .append(encode(entry.getValue()));
        }
        return result.toString();
    }

    static String signature(Map<String, String> parameters, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec((secret + "&").getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        return Base64.getEncoder()
            .encodeToString(mac.doFinal(("POST&%2F&" + encode(query(parameters))).getBytes(StandardCharsets.UTF_8)));
    }

    private JsonObject call(String action, String... fields) throws Exception {
        Map<String, String> parameters = new TreeMap<>();
        parameters.put("Action", action);
        parameters.put("Version", "2015-01-09");
        parameters.put("Format", "JSON");
        parameters.put("AccessKeyId", id);
        parameters.put("SignatureMethod", "HMAC-SHA1");
        parameters.put("SignatureVersion", "1.0");
        parameters.put(
            "SignatureNonce",
            UUID.randomUUID()
                .toString());
        parameters.put(
            "Timestamp",
            Instant.now()
                .truncatedTo(ChronoUnit.SECONDS)
                .toString());
        for (int i = 0; i < fields.length; i += 2) parameters.put(fields[i], fields[i + 1]);
        parameters.put("Signature", signature(parameters, secret));
        CertificateHttp.Response response = http.request(
            "POST",
            "https://alidns.aliyuncs.com/",
            "application/x-www-form-urlencoded; charset=utf-8",
            query(parameters).getBytes(StandardCharsets.UTF_8));
        JsonObject object = response.json();
        if (response.status >= 300 || object.has("Code")) {
            String code = diagnostic(object, "Code");
            JsonObject detail = object.has("AccessDeniedDetail") && object.get("AccessDeniedDetail")
                .isJsonObject() ? object.getAsJsonObject("AccessDeniedDetail") : new JsonObject();
            // Only allowlisted diagnostic fields; never log Message, request bodies, signatures or credentials.
            ProbeSettings.LOG.warn(
                "Alibaba DNS API rejected {} for zone {} (code={}, requestId={}, permissionType={}, policyType={}).",
                action,
                zone,
                code,
                diagnostic(object, "RequestId"),
                diagnostic(detail, "NoPermissionType"),
                diagnostic(detail, "PolicyType"));
            throw new CertificateHttp.Failure("alidns:" + action + ":" + code, response.retryAt());
        }
        return object;
    }

    private static String diagnostic(JsonObject object, String name) {
        JsonElement element = object.get(name);
        if (element == null || !element.isJsonPrimitive()) return "unavailable";
        String value = element.getAsString();
        return value.matches("[A-Za-z0-9_.:-]{1,100}") ? value : "unavailable";
    }

    private String find(String name, String value) throws Exception {
        if (!name.endsWith("." + zone)) throw new IOException("dns_record_outside_zone");
        for (int page = 1; page <= 20; page++) {
            JsonObject object = call(
                "DescribeSubDomainRecords",
                "DomainName",
                zone,
                "SubDomain",
                name,
                "Type",
                "TXT",
                "PageSize",
                "100",
                "PageNumber",
                Integer.toString(page));
            JsonArray records = object.getAsJsonObject("DomainRecords")
                .getAsJsonArray("Record");
            for (JsonElement element : records) {
                JsonObject record = element.getAsJsonObject();
                if ("TXT".equals(CertificateHttp.text(record, "Type"))
                    && value.equals(CertificateHttp.text(record, "Value")))
                    return CertificateHttp.text(record, "RecordId");
            }
            if (records.size() < 100) return "";
        }
        throw new IOException("dns_record_search_limit");
    }

    void present(String zone, String name, String value) throws Exception {
        if (!this.zone.equals(zone)) throw new IOException("dns_zone_changed");
        if (!find(name, value).isEmpty()) return; // Borrow existing verification; never delete it.
        JsonObject state = new JsonObject();
        state.addProperty("name", name);
        state.addProperty("value", value);
        state.addProperty("recordId", "");
        CertificateKeys.atomicWrite(
            journal,
            state.toString()
                .getBytes(StandardCharsets.UTF_8));
        String rr = name.substring(0, name.length() - zone.length() - 1);
        JsonObject created = call("AddDomainRecord", "DomainName", zone, "RR", rr, "Type", "TXT", "Value", value);
        String recordId = CertificateHttp.text(created, "RecordId");
        if (recordId.isEmpty()) throw new IOException("missing_dns_record_id");
        state.addProperty("recordId", recordId);
        CertificateKeys.atomicWrite(
            journal,
            state.toString()
                .getBytes(StandardCharsets.UTF_8));
    }

    void cleanup() throws Exception {
        if (!Files.exists(journal)) return;
        JsonObject state = new JsonParser().parse(new String(Files.readAllBytes(journal), StandardCharsets.UTF_8))
            .getAsJsonObject();
        // Find the exact generated value again: recover even if creation succeeded but its response was lost.
        String found = find(CertificateHttp.text(state, "name"), CertificateHttp.text(state, "value"));
        String saved = CertificateHttp.text(state, "recordId");
        if (!found.isEmpty() && (saved.isEmpty() || saved.equals(found))) {
            try {
                call("DeleteDomainRecord", "RecordId", found);
            } catch (CertificateHttp.Failure error) {
                if (!error.getMessage()
                    .equals("alidns:DeleteDomainRecord:InvalidRecordId.NotFound")) throw error;
            }
        } else if (!found.isEmpty()) throw new IOException("dns_record_ownership_changed");
        Files.delete(journal);
    }
}
