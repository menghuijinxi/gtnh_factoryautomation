package dev.gtnh.webshell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import org.junit.Test;

public class ServerAddressTest {
    @Test public void defaultsToHttpsAndRetainsNonstandardPort() {
        assertEquals("https://example.test:25565/", ServerAddress.normalize("  example.test:25565  "));
    }
    @Test public void normalizesHostAndDefaultPortWithoutChangingPathOrQuery() {
        assertEquals("https://example.test/Web?a=%2F#inventory",
            ServerAddress.normalize("HTTPS://EXAMPLE.TEST:443/Web?a=%2F#inventory"));
    }
    @Test public void acceptsLocalHttpAndIpv4() {
        assertEquals("http://192.0.2.1:8080/", ServerAddress.normalize("http://192.0.2.1:8080"));
    }
    @Test public void acceptsBracketedIpv6AndPort() {
        assertEquals("https://[2001:db8::1]:25565/", ServerAddress.normalize("[2001:db8::1]:25565"));
    }
    @Test public void acceptsUnicodeDomainAndPath() {
        assertEquals("https://xn--fsqu00a.xn--0zwm56d/库存", ServerAddress.normalize("例子.测试/库存"));
    }
    @Test public void rejectsEmptyAndInvalidHosts() {
        reject(""); reject("https://"); reject("https:///path"); reject("https://bad_host.test");
    }
    @Test public void rejectsCredentialsInsideAddress() {
        reject("https://user:password@example.test/"); reject("https://user%40name@example.test/");
    }
    @Test public void rejectsBadPorts() {
        reject("example.test:0"); reject("example.test:65536"); reject("example.test:");
        reject("example.test:abc"); reject("https://[2001:db8::1]:70000");
    }
    @Test public void rejectsNonWebSchemes() {
        reject("javascript:alert(1)"); reject("file:///secret"); reject("content://provider/file");
        reject("data:text/html,test"); reject("ftp://example.test"); reject("intent://example.test");
    }
    @Test public void rejectsAmbiguousWhitespaceAndBackslash() {
        reject("https://example.test/a b"); reject("https://example.test\n\n/path");
        reject("https://example.test\\@other.test");
    }
    private static void reject(String value) {
        assertThrows(value, IllegalArgumentException.class, () -> ServerAddress.normalize(value));
    }
}
