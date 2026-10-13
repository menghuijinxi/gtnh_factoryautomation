package dev.gtnh.factoryautomation.network;

import static org.junit.Assert.*;

import org.junit.Test;

import dev.gtnh.webaccount.PresentationData;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class WebPresentationNetworkTest {

    @Test
    public void binaryChunksFitVanillaPayloadAndRoundTripWithoutTrustedPlayerFields() {
        byte[] image = new byte[PresentationData.CHUNK];
        image[1] = 71;
        ByteBuf wire = Unpooled.buffer();
        try {
            WebPresentationNetwork.Packet packet = new WebPresentationNetwork.Packet(
                71,
                "{\"action\":\"chunk\",\"offset\":0}",
                image);
            packet.toBytes(wire);
            assertTrue(wire.readableBytes() < 32767);
            WebPresentationNetwork.Packet result = new WebPresentationNetwork.Packet();
            result.fromBytes(wire);
            assertEquals(71, result.sequence);
            assertEquals(packet.payload, result.payload);
            assertArrayEquals(image, result.data);
            assertEquals(0, wire.readableBytes());
        } finally {
            wire.release();
        }
    }

    @Test
    public void trailingBytesAndOversizedChunksAreRejected() {
        ByteBuf wire = Unpooled.buffer();
        try {
            new WebPresentationNetwork.Packet(1, "{}", new byte[0]).toBytes(wire);
            wire.writeByte(1);
            try {
                new WebPresentationNetwork.Packet().fromBytes(wire);
                fail();
            } catch (IllegalArgumentException expected) {}
            wire.clear();
            try {
                new WebPresentationNetwork.Packet(1, "{}", new byte[PresentationData.CHUNK + 1]).toBytes(wire);
                fail();
            } catch (IllegalArgumentException expected) {
                assertEquals(0, wire.readableBytes());
            }
        } finally {
            wire.release();
        }
    }
}
