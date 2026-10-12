package dev.gtnh.factoryautomation.network;

import static org.junit.Assert.*;

import org.junit.Test;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class WebAccountNetworkTest {

    @Test
    public void packetRoundTripDoesNotCarryPlayerIdentityAndRejectsOversizedPayload() {
        ByteBuf bytes = Unpooled.buffer();
        WebAccountNetwork.Packet packet = new WebAccountNetwork.Packet(27, "{\"action\":\"info\"}");
        packet.toBytes(bytes);
        WebAccountNetwork.Packet copy = new WebAccountNetwork.Packet();
        copy.fromBytes(bytes);
        assertEquals(packet.sequence, copy.sequence);
        assertEquals(packet.payload, copy.payload);
        assertFalse(copy.payload.contains("uuid"));
        bytes.release();
        ByteBuf large = Unpooled.buffer()
            .writeZero(8193);
        try {
            copy.fromBytes(large);
            fail("Accepted oversized packet");
        } catch (IllegalArgumentException expected) {
            assertEquals(8193, large.readableBytes());
        } finally {
            large.release();
        }
    }
}
