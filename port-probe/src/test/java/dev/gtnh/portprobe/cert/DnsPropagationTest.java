package dev.gtnh.portprobe.cert;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Hashtable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.naming.CommunicationException;
import javax.naming.NoInitialContextException;
import javax.naming.directory.Attribute;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.InitialDirContext;

import net.minecraft.launchwrapper.LaunchClassLoader;

import org.junit.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

public class DnsPropagationTest {

    private static final String VALUE = "0123456789012345678901234567890123456789012";
    private static final String NAME = "_acme-challenge.ae.example.com";

    private static JsonObject answer(String name, int type, String data) {
        JsonObject record = new JsonObject();
        record.addProperty("name", name);
        record.addProperty("type", type);
        record.addProperty("data", data);
        JsonArray answers = new JsonArray();
        answers.add(record);
        JsonObject response = new JsonObject();
        response.addProperty("Status", 0);
        response.addProperty("TC", false);
        response.add("Answer", answers);
        return response;
    }

    @Test
    public void requiresAllAuthoritativeServersAndFallsBackWhenEitherDnsLookupFails() throws Exception {
        AtomicInteger queries = new AtomicInteger();
        BasicAttribute servers = new BasicAttribute("NS");
        servers.add("ns1.example.com.");
        servers.add("ns2.example.com.");
        DnsPropagation.Resolver authoritative = DnsPropagation.authoritative((provider, name, type) -> {
            if (type.equals("NS")) return servers;
            queries.incrementAndGet();
            return new BasicAttribute("TXT", provider.contains("ns1.") ? VALUE : "old-challenge");
        });
        assertFalse(authoritative.ready("example.com", NAME, VALUE));
        assertEquals(2, queries.get());
        for (String failedType : new String[] { "NS", "TXT" }) {
            DnsPropagation.Resolver failed = DnsPropagation.authoritative((provider, name, type) -> {
                if (type.equals(failedType)) throw new CommunicationException("test network restriction");
                return servers;
            });
            try {
                failed.ready("example.com", NAME, VALUE);
                fail("A blocked query must report its DNS failure category");
            } catch (IOException expected) {
                assertEquals("dns_lookup_CommunicationException", expected.getMessage());
            }
            AtomicInteger https = new AtomicInteger();
            assertTrue(DnsPropagation.withHttpsFallback(failed, (method, url, type, body) -> {
                assertEquals("GET", method);
                assertEquals(DnsPropagation.DOH + "?name=" + NAME + "&type=16", url);
                assertEquals("application/dns-json", type);
                assertNull("Public DNS queries carry no Alibaba credentials or signed body", body);
                https.incrementAndGet();
                return CertificateHttp.jsonResponse(200, answer(NAME + ".", 16, VALUE).toString());
            })
                .ready("example.com", NAME, VALUE));
            assertEquals(1, https.get());
        }
    }

    @Test
    public void authoritativeSuccessAvoidsHttpsAndBlockedDnsIsNotRetriedEveryPoll() throws Exception {
        assertTrue(
            DnsPropagation
                .withHttpsFallback(
                    (zone, name, value) -> true,
                    (method, url, type, body) -> {
                        throw new AssertionError("Successful direct DNS must not require HTTPS");
                    })
                .ready("example.com", NAME, VALUE));
        AtomicInteger direct = new AtomicInteger();
        AtomicInteger https = new AtomicInteger();
        DnsPropagation.Resolver resolver = DnsPropagation.withHttpsFallback((zone, name, value) -> {
            direct.incrementAndGet();
            throw new IOException("dns_lookup_CommunicationException");
        }, (method, url, type, body) -> {
            int poll = https.incrementAndGet();
            return CertificateHttp.jsonResponse(200, answer(NAME, 16, poll == 1 ? "old-challenge" : VALUE).toString());
        });
        assertFalse(resolver.ready("example.com", NAME, VALUE));
        assertTrue(resolver.ready("example.com", NAME, VALUE));
        assertEquals(1, direct.get());
        assertEquals(2, https.get());
    }

    @Test
    public void acceptsExactTxtDataWithQuotedAndSplitRepresentations() {
        for (String data : new String[] { VALUE, "\"" + VALUE + "\"",
            "\"" + VALUE.substring(0, 20) + "\" \"" + VALUE.substring(20) + "\"" })
            assertTrue(
                DnsPropagation.matches(answer(NAME.toUpperCase(java.util.Locale.ROOT) + ".", 16, data), NAME, VALUE));
    }

    @Test
    public void rejectsIncorrectIncompleteAndFailedDnsResponses() {
        assertFalse(DnsPropagation.matches(answer("other.example.com", 16, VALUE), NAME, VALUE));
        assertFalse(DnsPropagation.matches(answer(NAME, 1, VALUE), NAME, VALUE));
        assertFalse(DnsPropagation.matches(answer(NAME, 16, "old-challenge"), NAME, VALUE));
        assertFalse(DnsPropagation.matches(answer(NAME, 16, "\"" + VALUE), NAME, VALUE));
        for (int status : new int[] { 2, 3 }) {
            JsonObject failed = answer(NAME, 16, VALUE);
            failed.addProperty("Status", status);
            assertFalse(DnsPropagation.matches(failed, NAME, VALUE));
        }
        JsonObject truncated = answer(NAME, 16, VALUE);
        truncated.addProperty("TC", true);
        assertFalse(DnsPropagation.matches(truncated, NAME, VALUE));
        for (String missing : new String[] { "name", "type", "data" }) {
            JsonObject incomplete = answer(NAME, 16, VALUE);
            incomplete.getAsJsonArray("Answer")
                .get(0)
                .getAsJsonObject()
                .remove(missing);
            assertFalse(DnsPropagation.matches(incomplete, NAME, VALUE));
        }
        assertFalse(DnsPropagation.matches(new JsonObject(), NAME, VALUE));
        JsonObject malformed = answer(NAME, 16, VALUE);
        malformed.add("TC", new JsonObject());
        assertFalse(DnsPropagation.matches(malformed, NAME, VALUE));
    }

    @Test
    public void httpsErrorsDoNotPassPropagationAndAllowLaterRecovery() throws Exception {
        AtomicInteger polls = new AtomicInteger();
        DnsPropagation.Resolver resolver = DnsPropagation
            .withHttpsFallback((zone, name, value) -> false, (method, url, type, body) -> {
                switch (polls.incrementAndGet()) {
                    case 1:
                        throw new IOException("connection_failed");
                    case 2:
                        return CertificateHttp.jsonResponse(503, answer(NAME, 16, VALUE).toString());
                    case 3:
                        return CertificateHttp.jsonResponse(200, "invalid-json");
                    default:
                        return CertificateHttp.jsonResponse(200, answer(NAME, 16, VALUE).toString());
                }
            });
        assertFalse(resolver.ready("example.com", NAME, VALUE));
        assertFalse(resolver.ready("example.com", NAME, VALUE));
        assertFalse(resolver.ready("example.com", NAME, VALUE));
        assertTrue(resolver.ready("example.com", NAME, VALUE));
    }

    @Test
    public void interruptionStopsDirectAndHttpsChecks() throws Exception {
        CertificateHttp.Transport noHttp = (method, url, type, body) -> {
            throw new AssertionError("An interrupted worker must not start another network call");
        };
        try {
            DnsPropagation.withHttpsFallback((zone, name, value) -> { throw new InterruptedException(); }, noHttp)
                .ready("example.com", NAME, VALUE);
            fail("Direct DNS interruption must be propagated");
        } catch (InterruptedException expected) {}
        try {
            DnsPropagation
                .withHttpsFallback(
                    (zone, name, value) -> false,
                    (method, url, type, body) -> { throw new InterruptedException(); })
                .ready("example.com", NAME, VALUE);
            fail("HTTPS interruption must be propagated");
        } catch (InterruptedException expected) {}
        Thread.currentThread()
            .interrupt();
        try {
            DnsPropagation
                .withHttpsFallback((zone, name, value) -> { throw new AssertionError("Already interrupted"); }, noHttp)
                .ready("example.com", NAME, VALUE);
            fail("An interrupted worker must stop immediately");
        } catch (InterruptedException expected) {} finally {
            Thread.interrupted();
        }
    }

    private static void reply(DatagramSocket dns) throws Exception {
        byte[] query = new byte[2048];
        DatagramPacket request = new DatagramPacket(query, query.length);
        dns.receive(request);
        int end = 12;
        while (query[end] != 0) end += (query[end] & 255) + 1;
        end += 5; // Root label, QTYPE and QCLASS.
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream response = new DataOutputStream(bytes);
        response.write(query, 0, 2); // Request ID.
        response.writeShort(0x8180);
        response.writeShort(1);
        response.writeShort(1);
        response.writeShort(0);
        response.writeShort(0);
        response.write(query, 12, end - 12);
        response.writeShort(0xc00c);
        response.writeShort(16); // TXT.
        response.writeShort(1);
        response.writeInt(60);
        response.writeShort(VALUE.length() + 1);
        response.writeByte(VALUE.length());
        response.write(VALUE.getBytes(StandardCharsets.US_ASCII));
        byte[] packet = bytes.toByteArray();
        dns.send(new DatagramPacket(packet, packet.length, request.getSocketAddress()));
    }

    @Test
    public void loadsJdkDnsProviderUnderForgeAndRestoresContextClassLoader() throws Exception {
        ClassLoader previous = Thread.currentThread()
            .getContextClassLoader();
        ExecutorService responder = Executors.newSingleThreadExecutor();
        try (LaunchClassLoader game = new LaunchClassLoader(new URL[0]);
            DatagramSocket dns = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"))) {
            dns.setSoTimeout(5000);
            Thread.currentThread()
                .setContextClassLoader(game);
            Hashtable<String, String> environment = new Hashtable<>();
            environment.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
            environment.put("java.naming.provider.url", "dns://127.0.0.1:" + dns.getLocalPort() + "/");
            try {
                new InitialDirContext(environment).close();
                fail("The unmodified Forge loader should reproduce the missing JDK DNS provider");
            } catch (NoInitialContextException expected) {
                assertTrue(expected.getRootCause() instanceof ClassNotFoundException);
            }
            Future<?> answer = responder.submit(() -> {
                try {
                    reply(dns);
                } catch (Exception failure) {
                    throw new RuntimeException(failure);
                }
            });
            Attribute records = DnsPropagation
                .lookup("dns://127.0.0.1:" + dns.getLocalPort() + "/", "_acme-challenge.ae.example.com", "TXT");
            assertEquals(1, records.size());
            assertEquals(
                VALUE,
                records.get(0)
                    .toString()
                    .replace("\"", ""));
            assertSame(
                "A DNS query must restore the game's context class loader",
                game,
                Thread.currentThread()
                    .getContextClassLoader());
            answer.get(5, TimeUnit.SECONDS);
        } finally {
            Thread.currentThread()
                .setContextClassLoader(previous);
            responder.shutdownNow();
        }
    }

    @Test
    public void failedLookupAlsoRestoresContextClassLoader() throws Exception {
        ClassLoader previous = Thread.currentThread()
            .getContextClassLoader();
        try (LaunchClassLoader game = new LaunchClassLoader(new URL[0])) {
            Thread.currentThread()
                .setContextClassLoader(game);
            try {
                DnsPropagation.lookup("invalid-provider:", "example.com", "TXT");
                fail("An invalid DNS provider URL must fail");
            } catch (javax.naming.NamingException expected) {
                assertSame(
                    game,
                    Thread.currentThread()
                        .getContextClassLoader());
            }
        } finally {
            Thread.currentThread()
                .setContextClassLoader(previous);
        }
    }
}
