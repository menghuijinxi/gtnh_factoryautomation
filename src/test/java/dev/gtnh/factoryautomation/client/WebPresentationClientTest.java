package dev.gtnh.factoryautomation.client;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.factoryautomation.network.WebPresentationNetwork;
import dev.gtnh.webaccount.PresentationData;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Drive the production client loop and packet codec, without a Minecraft window or a native GL context. */
public class WebPresentationClientTest {

    private final List<WebPresentationNetwork.Packet> sent = new ArrayList<>();
    private long now = 100000;
    private final WebPresentationClient client = new WebPresentationClient(
        packet -> sent.add(wire(packet)),
        () -> now,
        descriptor -> new PresentationData("客户端中文名", Collections.singletonList("机器类型：电路装配线")),
        Runnable::run);

    @Test
    public void disablingDuringPollingTakesPriorityOverTheReturnedImageTask() {
        connect();
        client.advance();
        assertEquals("poll", action());
        assertTrue("Background uploads must not disable the user's switch", client.canToggle());
        client.requestToggle();
        assertEquals("Wait for the current reply before sending control", 2, sent.size());
        reply("{\"enabled\":true,\"task\":{\"token\":\"old\"}}");
        assertEquals("toggle", action());
        assertFalse(
            json().get("enabled")
                .getAsBoolean());
        reply("{\"enabled\":false}");
        assertTrue(client.canToggle());
        int requests = sent.size();
        now += 60000;
        client.advance();
        assertEquals("No more work is requested after disabling", requests, sent.size());
        client.requestToggle();
        client.advance();
        assertEquals("toggle", action());
        assertTrue(
            json().get("enabled")
                .getAsBoolean());
        reply("{\"enabled\":true}");
        assertTrue(client.canToggle());
    }

    @Test
    public void disablingDuringAnImageUploadDoesNotSendAnotherChunk() {
        imageBegin();
        client.requestToggle();
        reply("{\"upload\":true,\"offset\":0}");
        assertEquals("toggle", action());
        assertFalse(
            json().get("enabled")
                .getAsBoolean());
    }

    @Test
    public void textAndImageRateLimitsRetryFromClientTicksAndRemainCancellable() {
        connect();
        client.advance();
        reply("{\"texts\":[{\"presentationKey\":\"" + repeat('a') + "\"}],\"textToken\":\"batch\"}");
        assertEquals("texts", action());
        byte[] rows = sent.get(sent.size() - 1).data;
        reply("{\"retry\":true}");
        int requests = sent.size();
        now += 999;
        client.advance();
        assertEquals(requests, sent.size());
        now++;
        client.advance();
        assertEquals("Retry must not depend on rendering another frame", requests + 1, sent.size());
        assertArrayEquals(rows, sent.get(sent.size() - 1).data);
        reply("{\"retry\":true}");
        client.requestToggle();
        client.advance();
        assertEquals("toggle", action());
    }

    @Test
    public void serverBusyRetainsTheImageInsteadOfAbandoningItsLease() {
        imageBegin();
        reply("{\"error\":\"presentation_busy\"}");
        now += 1000;
        client.advance();
        assertEquals("begin", action());
        reply("{\"upload\":true,\"offset\":0}");
        assertEquals("chunk", action());
        assertTrue(sent.get(sent.size() - 1).data.length > 24);
        reply("{\"done\":true}");
        assertEquals("poll", action());
    }

    @SuppressWarnings("unchecked")
    @Test
    public void negotiatedLanesKeepAllRepliesAndUploadSmallPngsInTheBeginPacket() throws Exception {
        client.advance();
        reply("{\"enabled\":true,\"pipeline\":3}");
        now += 500;
        client.advance();
        java.lang.reflect.Field field = WebPresentationClient.class.getDeclaredField("lanes");
        field.setAccessible(true);
        List<WebPresentationClient> workers = new ArrayList<>();
        workers.add(client);
        workers.addAll((List<WebPresentationClient>) field.get(client));
        assertEquals(3, workers.size());
        for (int n = 0; n < 3; n++) {
            final int lane = n;
            WebPresentationNetwork.Packet poll = sent.stream()
                .filter(packet -> {
                    JsonObject value = new JsonParser().parse(packet.payload)
                        .getAsJsonObject();
                    return "poll".equals(
                        value.get("action")
                            .getAsString())
                        && (value.has("lane") ? value.get("lane")
                            .getAsInt() : 0) == lane;
                })
                .reduce((a, b) -> b)
                .get();
            client.accept(
                new WebPresentationNetwork.Packet(
                    poll.sequence,
                    "{\"task\":{\"token\":\"task" + n + "\"}}",
                    new byte[0]));
        }
        client.advance();
        for (WebPresentationClient worker : workers) worker.encodeImage(
            new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB),
            new PresentationData("图标", Collections.emptyList()));
        client.advance();
        long begins = sent.stream()
            .filter(
                packet -> new JsonParser().parse(packet.payload)
                    .getAsJsonObject()
                    .get("action")
                    .getAsString()
                    .equals("begin") && packet.data.length > 24)
            .count();
        assertEquals("Every lane must retain its response and include PNG bytes", 3, begins);
        client.requestToggle();
        client.advance();
        assertTrue(((List<?>) field.get(client)).isEmpty());
    }

    @Test
    public void exactRateLimitDelayReplacesTheOldOneSecondPause() {
        imageBegin();
        reply("{\"retry\":true,\"retryAfterMs\":75}");
        int count = sent.size();
        now += 74;
        client.advance();
        assertEquals(count, sent.size());
        now++;
        client.advance();
        assertEquals(count + 1, sent.size());
    }

    private void imageBegin() {
        connect();
        client.advance();
        reply("{\"task\":{\"token\":\"image\"}}");
        client.encodeImage(
            new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB),
            new PresentationData("原生物品", Collections.emptyList()));
        client.advance();
        assertEquals("begin", action());
    }

    private void connect() {
        client.advance();
        assertEquals("hello", action());
        reply("{\"enabled\":true}");
        now += 500;
    }

    private void reply(String payload) {
        client
            .accept(wire(new WebPresentationNetwork.Packet(sent.get(sent.size() - 1).sequence, payload, new byte[0])));
        client.advance();
    }

    private JsonObject json() {
        return new JsonParser().parse(sent.get(sent.size() - 1).payload)
            .getAsJsonObject();
    }

    private String action() {
        return json().get("action")
            .getAsString();
    }

    private static String repeat(char value) {
        return String.join("", Collections.nCopies(64, String.valueOf(value)));
    }

    private static WebPresentationNetwork.Packet wire(WebPresentationNetwork.Packet packet) {
        ByteBuf bytes = Unpooled.buffer();
        try {
            packet.toBytes(bytes);
            WebPresentationNetwork.Packet decoded = new WebPresentationNetwork.Packet();
            decoded.fromBytes(bytes);
            return decoded;
        } finally {
            bytes.release();
        }
    }
}
