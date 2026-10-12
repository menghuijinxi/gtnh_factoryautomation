package dev.gtnh.portprobe.cert;

import static org.junit.Assert.*;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

public class AliDnsTest {

    private static Map<String, String> fields(byte[] body) throws Exception {
        Map<String, String> fields = new HashMap<>();
        for (String field : new String(body, StandardCharsets.UTF_8).split("&")) {
            String[] parts = field.split("=", 2);
            fields.put(URLDecoder.decode(parts[0], "UTF-8"), URLDecoder.decode(parts[1], "UTF-8"));
        }
        return fields;
    }

    @Test
    public void queryTargetsDelegatedZoneAndBorrowedTxtIsNeverDeleted() throws Exception {
        Path directory = Files.createTempDirectory("singleport-alidns-test-");
        try {
            AtomicInteger calls = new AtomicInteger();
            AliDns dns = new AliDns("ae.example.com", "test-id", "test-secret", (method, url, type, body) -> {
                Map<String, String> fields = fields(body);
                assertEquals("DescribeSubDomainRecords", fields.get("Action"));
                assertEquals("ae.example.com", fields.get("DomainName"));
                assertEquals("_acme-challenge.ae.example.com", fields.get("SubDomain"));
                calls.incrementAndGet();
                return CertificateHttp.jsonResponse(
                    200,
                    "{\"DomainRecords\":{\"Record\":[{\"RecordId\":\"borrowed\",\"Type\":\"TXT\",\"Value\":\"existing-validation\"}]}}");
            }, directory.resolve("dns-record.json"));
            dns.present("ae.example.com", "_acme-challenge.ae.example.com", "existing-validation");
            dns.cleanup();
            assertEquals("Borrowed TXT records must not be added or deleted", 1, calls.get());
            assertFalse(Files.exists(directory.resolve("dns-record.json")));
        } finally {
            Files.deleteIfExists(directory.resolve("dns-record.json"));
            Files.delete(directory);
        }
    }

    @Test
    public void deniedQueryIdentifiesActionAndHonoursRetryAfter() throws Exception {
        Path directory = Files.createTempDirectory("singleport-alidns-test-");
        try {
            AliDns dns = new AliDns("example.com", "test-id", "test-secret", (method, url, type, body) -> {
                assertEquals("example.com", fields(body).get("DomainName"));
                return new CertificateHttp.Response(
                    403,
                    ("{\"Code\":\"Forbidden.RAM\",\"RequestId\":\"test-request\",\"Message\":\"request includes test-id and test-secret\",\"AccessDeniedDetail\":{\"NoPermissionType\":\"ImplicitDeny\",\"PolicyType\":\"AccountLevelIdentityBasedPolicy\"}}")
                        .getBytes(StandardCharsets.UTF_8),
                    Collections.singletonMap("Retry-After", Collections.singletonList("3600")));
            }, directory.resolve("dns-record.json"));
            long before = System.currentTimeMillis();
            try {
                dns.present("example.com", "_acme-challenge.ae.example.com", "new-validation");
                fail("A denied DNS request must stop certificate issuance");
            } catch (CertificateHttp.Failure expected) {
                assertEquals("alidns:DescribeSubDomainRecords:Forbidden.RAM", expected.getMessage());
                assertTrue(expected.retryAt >= before + 3600000);
                assertFalse(
                    expected.getMessage()
                        .contains("test-secret"));
            }
            assertFalse(Files.exists(directory.resolve("dns-record.json")));
        } finally {
            Files.deleteIfExists(directory.resolve("dns-record.json"));
            Files.delete(directory);
        }
    }
}
