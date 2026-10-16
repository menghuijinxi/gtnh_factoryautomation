package dev.gtnh.factoryautomation.network;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.client.C17PacketCustomPayload;

import org.junit.Test;

import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import dev.gtnh.factoryautomation.blueprint.BlueprintGeometry;
import dev.gtnh.factoryautomation.blueprint.BlueprintSelection;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class BlueprintNetworkTest {

    @Test
    public void largeNeiImportFitsTheActualVanillaClientPacketLimit() {
        for (int size : new int[] { 1, BlueprintNetwork.PREVIEW_CHUNK_BYTES - 1, BlueprintNetwork.PREVIEW_CHUNK_BYTES,
            BlueprintNetwork.PREVIEW_CHUNK_BYTES + 1, 32766, 32767, 32768, 96 * 1024, BlueprintData.MAX_BYTES }) {
            byte[] preview = new byte[size];
            new Random(71).nextBytes(preview);
            List<BlueprintNetwork.Request> requests = fragments(preview);
            BlueprintNetwork.PendingRequests pending = new BlueprintNetwork.PendingRequests();
            for (int i = 0; i < requests.size(); i++) {
                pending.offer(clientRoundTrip(requests.get(i)), i);
                if (i + 1 < requests.size()) assertNull(pending.poll());
            }
            BlueprintNetwork.Request complete = pending.poll();
            assertNotNull(complete);
            assertEquals(11, complete.action);
            assertEquals(8, complete.slot);
            assertArrayEquals(preview, complete.preview);
            assertNull(pending.poll());
            if (size == BlueprintData.MAX_BYTES) assertTrue(requests.size() > 8);
        }
    }

    @Test
    public void compressedLargeBlueprintKeepsEveryCoordinateAfterFragmentedImport() {
        List<BlueprintData.Cell> cells = new ArrayList<>();
        for (BlockPos position : BlueprintGeometry.region(new BlockPos(-32, 0, -16), new BlockPos(31, 31, -1)))
            cells.add(new BlueprintData.Cell(position, "minecraft:air", 0, null, new NBTTagCompound()));
        BlueprintData original = new BlueprintData("Large NEI projection", cells, false, 3);
        byte[] encoded = original.encode();
        assertTrue(encoded.length >= 32767);
        BlueprintNetwork.PendingRequests pending = new BlueprintNetwork.PendingRequests();
        for (BlueprintNetwork.Request fragment : fragments(encoded)) pending.offer(clientRoundTrip(fragment), 0);
        BlueprintData restored = BlueprintData.decode(pending.poll().preview);
        assertEquals(original.id, restored.id);
        assertEquals(original.name, restored.name);
        assertEquals(original.frontFacing, restored.frontFacing);
        assertEquals(original.cells.size(), restored.cells.size());
        for (int i = 0; i < cells.size(); i++) assertEquals(cells.get(i).relative, restored.cells.get(i).relative);
        assertNull(pending.poll());
    }

    @Test
    public void incompleteOutOfOrderAndMixedImportsNeverReachTheSaveQueueAndCanBeRetried() {
        byte[] preview = new byte[4 * BlueprintNetwork.PREVIEW_CHUNK_BYTES + 17];
        new Random(37).nextBytes(preview);
        List<BlueprintNetwork.Request> fragments = fragments(preview);
        for (int mismatch = 0; mismatch < 5; mismatch++) {
            BlueprintNetwork.PendingRequests pending = new BlueprintNetwork.PendingRequests();
            pending.offer(clientRoundTrip(fragments.get(0)), 0);
            assertNull(pending.poll());
            BlueprintNetwork.Request invalid = clientRoundTrip(fragments.get(1));
            switch (mismatch) {
                case 0:
                    invalid.transfer = UUID.randomUUID();
                    break;
                case 1:
                    invalid.slot = 7;
                    break;
                case 2:
                    invalid.total++;
                    break;
                case 3:
                    invalid.offset++;
                    break;
                default:
                    pending.offer(clientRoundTrip(fragments.get(1)), 0);
                    break;
            }
            pending.offer(invalid, 0);
            for (int i = 2; i < fragments.size(); i++) pending.offer(clientRoundTrip(fragments.get(i)), 0);
            assertNull(pending.poll());
            for (BlueprintNetwork.Request fragment : fragments) pending.offer(clientRoundTrip(fragment), 0);
            assertArrayEquals(preview, pending.poll().preview);
            assertNull(pending.poll());
        }
        BlueprintNetwork.PendingRequests missingStart = new BlueprintNetwork.PendingRequests();
        for (int i = 1; i < fragments.size(); i++) missingStart.offer(clientRoundTrip(fragments.get(i)), 0);
        assertNull(missingStart.poll());
    }

    @Test
    public void interruptedImportsExpireAndANewImportReplacesTheOldTransfer() {
        List<BlueprintNetwork.Request> first = fragments(new byte[BlueprintNetwork.PREVIEW_CHUNK_BYTES + 1]);
        byte[] replacement = new byte[BlueprintNetwork.PREVIEW_CHUNK_BYTES + 2];
        replacement[0] = 73;
        List<BlueprintNetwork.Request> second = fragments(replacement);
        BlueprintNetwork.PendingRequests pending = new BlueprintNetwork.PendingRequests();
        pending.offer(clientRoundTrip(first.get(0)), 0);
        pending.expire(BlueprintNetwork.PREVIEW_TIMEOUT_NANOS);
        pending.offer(clientRoundTrip(first.get(1)), BlueprintNetwork.PREVIEW_TIMEOUT_NANOS);
        assertNull(pending.poll());
        pending.offer(clientRoundTrip(first.get(0)), BlueprintNetwork.PREVIEW_TIMEOUT_NANOS);
        for (BlueprintNetwork.Request fragment : second)
            pending.offer(clientRoundTrip(fragment), BlueprintNetwork.PREVIEW_TIMEOUT_NANOS);
        assertArrayEquals(replacement, pending.poll().preview);
        assertNull(pending.poll());
        pending.offer(clientRoundTrip(first.get(1)), BlueprintNetwork.PREVIEW_TIMEOUT_NANOS);
        assertNull(pending.poll());
    }

    @Test
    public void singlePacketImportsCancelPartialTransfersAndOrdinaryRequestsKeepTheirQueueLimit() {
        List<BlueprintNetwork.Request> fragments = fragments(new byte[BlueprintNetwork.PREVIEW_CHUNK_BYTES + 1]);
        BlueprintNetwork.PendingRequests pending = new BlueprintNetwork.PendingRequests();
        pending.offer(clientRoundTrip(fragments.get(0)), 0);
        pending.offer(clientRoundTrip(fragments(new byte[] { 73 }).get(0)), 0);
        pending.offer(clientRoundTrip(fragments.get(1)), 0);
        assertArrayEquals(new byte[] { 73 }, pending.poll().preview);
        assertNull(pending.poll());
        for (int i = 0; i < 9; i++) pending.offer(new BlueprintNetwork.Request(12, 8), 0);
        for (int i = 0; i < 8; i++) assertEquals(12, pending.poll().action);
        assertNull(pending.poll());
    }

    @Test
    public void invalidImportSizesAndSlotsAreRejectedBeforeAnyPacketIsSent() {
        List<BlueprintNetwork.Request> sent = new ArrayList<>();
        assertThrows(IllegalArgumentException.class, () -> BlueprintNetwork.sendPreview(new byte[0], 0, sent::add));
        assertThrows(
            IllegalArgumentException.class,
            () -> BlueprintNetwork.sendPreview(new byte[BlueprintData.MAX_BYTES + 1], 0, sent::add));
        assertThrows(IllegalArgumentException.class, () -> BlueprintNetwork.sendPreview(new byte[1], -1, sent::add));
        assertThrows(IllegalArgumentException.class, () -> BlueprintNetwork.sendPreview(new byte[1], 9, sent::add));
        assertTrue(sent.isEmpty());
    }

    @Test
    public void oversizedSinglePacketsAndMalformedFragmentHeadersAreRejected() {
        ByteBuf buffer = Unpooled.buffer();
        try {
            BlueprintNetwork.Request legacy = new BlueprintNetwork.Request(11, 8);
            legacy.preview = new byte[32759];
            assertArrayEquals(legacy.preview, clientRoundTrip(legacy).preview);
            BlueprintNetwork.Request oversized = new BlueprintNetwork.Request(11, 8);
            oversized.preview = new byte[32760];
            assertThrows(IllegalArgumentException.class, () -> oversized.toBytes(buffer));
            assertEquals(0, buffer.readableBytes());
            List<BlueprintNetwork.Request> fragments = fragments(new byte[BlueprintNetwork.PREVIEW_CHUNK_BYTES + 1]);
            for (int mismatch = 0; mismatch < 5; mismatch++) {
                BlueprintNetwork.Request invalid = clientRoundTrip(fragments.get(0));
                switch (mismatch) {
                    case 0:
                        invalid.total = BlueprintData.MAX_BYTES + 1;
                        break;
                    case 1:
                        invalid.offset = -1;
                        break;
                    case 2:
                        invalid.offset = invalid.total;
                        break;
                    case 3:
                        invalid.total = 0;
                        break;
                    default:
                        invalid.preview = new byte[0];
                        break;
                }
                assertThrows(IllegalArgumentException.class, () -> invalid.toBytes(buffer));
                assertEquals(0, buffer.readableBytes());
            }
            buffer.writeByte(15)
                .writeByte(8)
                .writeLong(0)
                .writeLong(0)
                .writeInt(Integer.MAX_VALUE)
                .writeInt(0)
                .writeInt(1)
                .writeByte(0);
            assertThrows(IllegalArgumentException.class, () -> new BlueprintNetwork.Request().fromBytes(buffer));
            buffer.clear();
            fragments.get(0)
                .toBytes(buffer);
            buffer.writeByte(0);
            assertThrows(IllegalArgumentException.class, () -> new BlueprintNetwork.Request().fromBytes(buffer));
        } finally {
            buffer.release();
        }
    }

    @Test
    public void projectionPinRequestKeepsItsActionAndHeldSlotAndRejectsUnknownActions() {
        BlueprintNetwork.Request result = roundTrip(new BlueprintNetwork.Request(12, 8));
        assertEquals(12, result.action);
        assertEquals(8, result.slot);
        BlueprintNetwork.Request undo = roundTrip(new BlueprintNetwork.Request(14, 8));
        assertEquals(14, undo.action);
        assertEquals(8, undo.slot);
        assertThrows(IllegalArgumentException.class, () -> roundTrip(new BlueprintNetwork.Request(16, 8)));
        assertThrows(IllegalArgumentException.class, () -> roundTrip(new BlueprintNetwork.Request(12, 9)));
    }

    @Test
    public void airSelectionRequestKeepsItsActionAndHeldSlot() {
        BlueprintNetwork.Request result = roundTrip(new BlueprintNetwork.Request(13, 8));
        assertEquals(13, result.action);
        assertEquals(8, result.slot);
        assertThrows(IllegalArgumentException.class, () -> roundTrip(new BlueprintNetwork.Request(13, 9)));
    }

    @Test
    public void selectionTransmitsLargeGroupIdsAndEntireCategoryWithoutByteTruncation() {
        BlueprintNetwork.Request input = new BlueprintNetwork.Request(10, 0);
        input.window = 201;
        input.group = 20000;
        input.category = 1;
        input.checked = false;
        BlueprintNetwork.Request result = roundTrip(input);
        assertEquals(201, result.window);
        assertEquals(20000, result.group);
        assertEquals(1, result.category);
        assertFalse(result.checked);
        input.group = -1;
        input.category = -1;
        input.checked = true;
        result = roundTrip(input);
        assertEquals(-1, result.group);
        assertEquals(-1, result.category);
        assertTrue(result.checked);
        input.group = BlueprintSelection.INVERT_CATEGORY;
        for (int category = -1; category <= 3; category++) {
            input.category = category;
            result = roundTrip(input);
            assertEquals(BlueprintSelection.INVERT_CATEGORY, result.group);
            assertEquals(category, result.category);
            assertEquals(201, result.window);
        }
    }

    @Test
    public void importPayloadUsesBoundedPacketAndKeepsHeldSlot() {
        BlueprintNetwork.Request input = new BlueprintNetwork.Request(11, 8);
        input.preview = new byte[] { 7, 6, 5, 4 };
        BlueprintNetwork.Request result = roundTrip(input);
        assertEquals(8, result.slot);
        assertArrayEquals(input.preview, result.preview);
        ByteBuf buffer = Unpooled.buffer();
        try {
            buffer.writeByte(11)
                .writeByte(0)
                .writeInt(Integer.MAX_VALUE);
            assertThrows(IllegalArgumentException.class, () -> new BlueprintNetwork.Request().fromBytes(buffer));
        } finally {
            buffer.release();
        }
    }

    @Test
    public void malformedSelectionsCannotNameUnknownCategoryOrNegativeGroup() {
        BlueprintNetwork.Request input = new BlueprintNetwork.Request(10, 0);
        input.category = 4;
        assertThrows(IllegalArgumentException.class, () -> roundTrip(input));
        input.category = 0;
        input.group = BlueprintSelection.INVERT_CATEGORY - 1;
        assertThrows(IllegalArgumentException.class, () -> roundTrip(input));
    }

    private static BlueprintNetwork.Request roundTrip(BlueprintNetwork.Request input) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            input.toBytes(buffer);
            BlueprintNetwork.Request result = new BlueprintNetwork.Request();
            result.fromBytes(buffer);
            assertEquals(0, buffer.readableBytes());
            return result;
        } finally {
            buffer.release();
        }
    }

    private static List<BlueprintNetwork.Request> fragments(byte[] preview) {
        List<BlueprintNetwork.Request> requests = new ArrayList<>();
        BlueprintNetwork.sendPreview(preview, 8, requests::add);
        return requests;
    }

    private static BlueprintNetwork.Request clientRoundTrip(BlueprintNetwork.Request input) {
        ByteBuf buffer = Unpooled.buffer();
        ByteBuf payload = null;
        ByteBuf received = null;
        try {
            buffer.writeByte(0); // Include SimpleNetworkWrapper's discriminator, just like the actual codec.
            input.toBytes(buffer);
            payload = buffer.copy();
            C17PacketCustomPayload packet = (C17PacketCustomPayload) new FMLProxyPacket(payload, "factoryblueprint")
                .toC17Packet();
            assertTrue(packet.func_149558_e().length < 32767);
            received = Unpooled.wrappedBuffer(packet.func_149558_e());
            assertEquals(0, received.readByte());
            BlueprintNetwork.Request result = new BlueprintNetwork.Request();
            result.fromBytes(received);
            assertEquals(0, received.readableBytes());
            return result;
        } finally {
            if (received != null) received.release();
            if (payload != null) payload.release();
            buffer.release();
        }
    }
}
