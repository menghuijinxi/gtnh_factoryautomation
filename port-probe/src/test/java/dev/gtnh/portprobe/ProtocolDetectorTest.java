package dev.gtnh.portprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.embedded.EmbeddedChannel;

public class ProtocolDetectorTest {

    private static ChannelInitializer<Channel> original(final AtomicInteger initialized,
        final AtomicInteger activated) {
        return new ChannelInitializer<Channel>() {

            @Override
            protected void initChannel(Channel channel) {
                initialized.incrementAndGet();
                channel.pipeline()
                    .addLast("test_minecraft", new ChannelInboundHandlerAdapter() {

                        @Override
                        public void channelActive(ChannelHandlerContext context) {
                            activated.incrementAndGet();
                            context.fireChannelActive();
                        }
                    });
            }
        };
    }

    private static String outbound(EmbeddedChannel channel) {
        StringBuilder response = new StringBuilder();
        for (ByteBuf part = (ByteBuf) channel.readOutbound(); part != null; part = (ByteBuf) channel.readOutbound()) {
            try {
                response.append(part.toString(StandardCharsets.UTF_8));
            } finally {
                part.release();
            }
        }
        return response.toString();
    }

    private static EmbeddedChannel probe(ChannelInitializer<Channel> initializer) {
        // Netty 4.0 EmbeddedEventLoop cannot schedule timers; the real TCP test covers the wrapper/timeout.
        ProtocolDetector detector = new ProtocolDetector(initializer);
        EmbeddedChannel channel = new EmbeddedChannel(detector);
        channel.pipeline()
            .addBefore(
                channel.pipeline()
                    .context(detector)
                    .name(),
                "http_probe_timeout",
                new ChannelInboundHandlerAdapter());
        return channel;
    }

    @Test
    public void fragmentedHttpReachesStatusWithoutCreatingMinecraftHandlers() {
        AtomicInteger initialized = new AtomicInteger();
        AtomicInteger activated = new AtomicInteger();
        EmbeddedChannel channel = probe(original(initialized, activated));
        try {
            for (byte value : "GET /api/v1/status HTTP/1.1\r\nConnection: close\r\nHost: test\r\n\r\n"
                .getBytes(StandardCharsets.US_ASCII)) {
                channel.writeInbound(Unpooled.wrappedBuffer(new byte[] { value }));
            }
            String response = outbound(channel);
            assertTrue(response, response.startsWith("HTTP/1.1 200 OK"));
            assertTrue(response, response.contains("\"sharedMinecraftPort\":true"));
            assertEquals(0, initialized.get());
            assertEquals(0, activated.get());
            assertFalse(channel.isOpen());
        } finally {
            channel.finish();
        }
    }

    @Test
    public void minecraftLengthEqualToLetterGIsNotMistakenForHttp() {
        AtomicInteger initialized = new AtomicInteger();
        AtomicInteger activated = new AtomicInteger();
        EmbeddedChannel channel = probe(original(initialized, activated));
        try {
            channel.writeInbound(Unpooled.wrappedBuffer(new byte[] { 'G' }));
            assertNull(channel.readInbound());
            assertEquals(0, initialized.get());
            channel.writeInbound(Unpooled.wrappedBuffer(new byte[] { 0, 5, 1 }));
            ByteBuf data = (ByteBuf) channel.readInbound();
            assertEquals(4, data.readableBytes());
            assertEquals('G', data.readUnsignedByte());
            assertEquals(0, data.readUnsignedByte());
            assertEquals(5, data.readUnsignedByte());
            assertEquals(1, data.readUnsignedByte());
            data.release();
            assertEquals(1, initialized.get());
            assertEquals(1, activated.get());
            assertNull(
                channel.pipeline()
                    .get("http_probe_detect"));
            assertNull(
                channel.pipeline()
                    .get("http_probe_timeout"));
            // Later bytes are not sniffed again, including an HTTP-looking game payload.
            channel.writeInbound(Unpooled.copiedBuffer("GET ", StandardCharsets.US_ASCII));
            ByteBuf later = (ByteBuf) channel.readInbound();
            assertEquals("GET ", later.toString(StandardCharsets.US_ASCII));
            later.release();
            assertEquals(1, activated.get());
        } finally {
            channel.finish();
        }
    }

    @Test
    public void legacyPingIsForwardedImmediatelyAndUnchanged() {
        AtomicInteger initialized = new AtomicInteger();
        AtomicInteger activated = new AtomicInteger();
        EmbeddedChannel channel = probe(original(initialized, activated));
        try {
            channel.writeInbound(Unpooled.wrappedBuffer(new byte[] { (byte) 254 }));
            ByteBuf ping = (ByteBuf) channel.readInbound();
            assertEquals(254, ping.readUnsignedByte());
            ping.release();
            assertEquals(1, initialized.get());
            assertEquals(1, activated.get());
        } finally {
            channel.finish();
        }
    }

    @Test
    public void minecraftLengthEqualToTlsHandshakeTypeStillActivatesMinecraft() {
        AtomicInteger initialized = new AtomicInteger();
        AtomicInteger activated = new AtomicInteger();
        EmbeddedChannel channel = probe(original(initialized, activated));
        try {
            channel.writeInbound(Unpooled.wrappedBuffer(new byte[] { 22 }));
            assertEquals(0, initialized.get());
            channel.writeInbound(Unpooled.wrappedBuffer(new byte[] { 0, 5 }));
            ByteBuf bytes = (ByteBuf) channel.readInbound();
            assertEquals(3, bytes.readableBytes());
            assertEquals(22, bytes.readUnsignedByte());
            assertEquals(0, bytes.readUnsignedByte());
            assertEquals(5, bytes.readUnsignedByte());
            bytes.release();
            assertEquals(1, initialized.get());
            assertEquals(1, activated.get());
        } finally {
            channel.finish();
        }
    }

    @Test
    public void fragmentedClientHelloWithoutCertificateClosesWithoutCreatingMinecraft() {
        AtomicInteger initialized = new AtomicInteger();
        AtomicInteger activated = new AtomicInteger();
        EmbeddedChannel channel = probe(original(initialized, activated));
        ProbeTls.clear();
        try {
            byte[] prefix = { 22, 3, 1, 0, 45, 1, 0, 0, 41, 3, 3 };
            for (int i = 0; i < prefix.length; i++) {
                channel.writeInbound(Unpooled.wrappedBuffer(new byte[] { prefix[i] }));
                assertEquals(0, initialized.get());
                if (i < prefix.length - 1) assertTrue(channel.isOpen());
            }
            assertEquals(0, activated.get());
            assertFalse(channel.isOpen());
        } finally {
            channel.finish();
        }
    }

    @Test
    public void headAndUnknownRoutesAndUnsupportedMethodsReturnBoundedResponses() {
        String[] requests = { "HEAD /api/v1/status HTTP/1.1\r\nConnection: close\r\nHost: test\r\n\r\n",
            "GET /missing HTTP/1.1\r\nConnection: close\r\nHost: test\r\n\r\n",
            "POST /api/v1/status HTTP/1.1\r\nConnection: close\r\nHost: test\r\nContent-Length: 0\r\n\r\n" };
        String[] statuses = { "200 OK", "404 Not Found", "405 Method Not Allowed" };
        for (int i = 0; i < requests.length; i++) {
            EmbeddedChannel channel = probe(original(new AtomicInteger(), new AtomicInteger()));
            try {
                channel.writeInbound(Unpooled.copiedBuffer(requests[i], StandardCharsets.US_ASCII));
                String response = outbound(channel);
                assertTrue(response, response.startsWith("HTTP/1.1 " + statuses[i]));
                assertTrue(response, response.contains("Connection: close"));
                if (i == 0) assertEquals("", response.substring(response.indexOf("\r\n\r\n") + 4));
            } finally {
                channel.finish();
            }
        }
    }

    @Test
    public void sameConnectionSupportsSequentialAndPipelinedRequestsIncludingHead() {
        EmbeddedChannel channel = probe(original(new AtomicInteger(), new AtomicInteger()));
        try {
            channel.writeInbound(
                Unpooled.copiedBuffer("GET /api/v1/status HTTP/1.1\r\nHost: test\r\n\r\n", StandardCharsets.US_ASCII));
            assertTrue(outbound(channel).contains("Connection: keep-alive"));
            assertTrue(channel.isOpen());
            channel.writeInbound(
                Unpooled.copiedBuffer(
                    "HEAD /api/v1/status HTTP/1.1\r\nHost: test\r\n\r\n"
                        + "GET /missing HTTP/1.1\r\nHost: test\r\nConnection: close\r\n\r\n",
                    StandardCharsets.US_ASCII));
            String response = outbound(channel);
            assertTrue(response, response.startsWith("HTTP/1.1 200"));
            int second = response.indexOf("HTTP/1.1 404");
            assertEquals(response.indexOf("\r\n\r\n") + 4, second);
            assertTrue(response.contains("not_found"));
            assertFalse(channel.isOpen());
        } finally {
            channel.finish();
        }
    }

    @Test
    public void inventoryVisibleKeysFitTheRequestLineLimit() {
        EmbeddedChannel channel = probe(original(new AtomicInteger(), new AtomicInteger()));
        try {
            StringBuilder request = new StringBuilder("GET /api/v1/status?");
            for (int n = 0; n < 24; n++) {
                request.append("seen")
                    .append(n)
                    .append('=');
                for (int key = 0; key < 3; key++) {
                    if (key > 0) request.append("%2C");
                    for (int digit = 0; digit < 64; digit++) request.append('a');
                }
                request.append('&');
            }
            request.append("version=9223372036854775807 HTTP/1.1\r\nHost: test\r\nConnection: close\r\n\r\n");
            assertTrue(request.length() > 4096);
            channel.writeInbound(Unpooled.copiedBuffer(request, StandardCharsets.US_ASCII));
            String response = outbound(channel);
            assertTrue(response, response.startsWith("HTTP/1.1 200 OK"));
        } finally {
            channel.finish();
        }
    }

    @Test
    public void disabledProbeReturnsOriginalInitializer() {
        ChannelInitializer<Channel> initializer = original(new AtomicInteger(), new AtomicInteger());
        ProbeSettings.enabled = false;
        try {
            assertTrue(initializer == ProbeHooks.wrap(initializer));
        } finally {
            ProbeSettings.enabled = true;
        }
    }
}
