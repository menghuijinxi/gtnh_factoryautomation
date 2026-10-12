package dev.gtnh.factoryautomation.network;

import static org.junit.Assert.*;

import java.net.InetSocketAddress;

import org.junit.Test;

import dev.gtnh.webaccount.WebAddress;

public class WebAddressTest {

    private static InetSocketAddress peer(int port) {
        return InetSocketAddress.createUnresolved("192.0.2.123", port);
    }

    @Test
    public void switchesServersWithoutRetainingAnyPreviousAddress() {
        assertEquals(
            "https://vat-n68.mutong1.com:21134",
            WebAddress.gameOrigin("vat-n68.mutong1.com:21134", peer(21134), ""));
        assertEquals("https://second.example:25565", WebAddress.gameOrigin("second.example", peer(25565), ""));
        assertEquals("https://192.0.2.8:24444", WebAddress.gameOrigin("192.0.2.8:24444", peer(24444), ""));
        assertEquals(
            "https://vat-n68.mutong1.com:21134",
            WebAddress.gameOrigin("vat-n68.mutong1.com:21134", peer(21134), ""));
    }

    @Test
    public void usesLiveSrvPortPreservesDomainAndSupportsLanAndIpv6() {
        assertEquals("https://play.example:21134", WebAddress.gameOrigin("play.example", peer(21134), ""));
        assertEquals("https://192.0.2.123:25565", WebAddress.gameOrigin("", peer(25565), ""));
        assertEquals("https://[2001:db8::1]:21134", WebAddress.gameOrigin("[2001:db8::1]:21134", peer(21134), ""));
        assertEquals("https://[2001:db8::1]:25565", WebAddress.gameOrigin("2001:db8::1", peer(25565), ""));
        assertEquals("", WebAddress.gameOrigin("previous.example", null, ""));
    }

    @Test
    public void serverOverrideIsOptionalAndNormalizesIdnAndHttpsDefaultPort() {
        assertEquals(
            "https://web.example",
            WebAddress.gameOrigin("game.example", peer(25565), "https://WEB.example:443/"));
        assertEquals("https://web.example:21134", WebAddress.gameOrigin("", null, "https://web.example:21134"));
        assertEquals("https://xn--fiqs8s.example:21134", WebAddress.gameOrigin("中国.example", peer(21134), ""));
        assertEquals("https://web.example", WebAddress.requestOrigin("WEB.example:443"));
        assertEquals("https://[2001:db8::1]:21134", WebAddress.httpsOrigin("https://[2001:db8::1]:21134"));
    }

    @Test
    public void rejectsAmbiguousAuthoritiesAndUnsafeUrlSchemes() {
        for (String host : new String[] { "", "web.example:0", "web.example:65536", "web.example:", "web.example/",
            "web.example?x", "user@web.example", "web.example#x", " web.example", "web.example,other.example",
            "web.example\\other", "2001:db8::1", "[2001:db8::1]:bad", "web.example\r\nX:1" }) {
            try {
                WebAddress.requestOrigin(host);
                fail("Accepted host " + host);
            } catch (IllegalArgumentException expected) {}
        }
        for (String url : new String[] { "http://web.example", "file:///C:/secret", "https://user@web.example",
            "https://web.example/path", "https://web.example?x", "https://web.example#x", "https://web.example:0" }) {
            try {
                WebAddress.httpsOrigin(url);
                fail("Accepted URL " + url);
            } catch (IllegalArgumentException expected) {}
        }
    }
}
