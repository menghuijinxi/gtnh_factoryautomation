package dev.gtnh.factoryautomation.network;

import static org.junit.Assert.*;

import org.junit.Test;

import dev.gtnh.factoryautomation.blueprint.BlueprintSelection;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class BlueprintNetworkTest {

    @Test
    public void projectionPinRequestKeepsItsActionAndHeldSlotAndRejectsUnknownActions() {
        BlueprintNetwork.Request result = roundTrip(new BlueprintNetwork.Request(12, 8));
        assertEquals(12, result.action);
        assertEquals(8, result.slot);
        BlueprintNetwork.Request undo = roundTrip(new BlueprintNetwork.Request(14, 8));
        assertEquals(14, undo.action);
        assertEquals(8, undo.slot);
        assertThrows(IllegalArgumentException.class, () -> roundTrip(new BlueprintNetwork.Request(15, 8)));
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
}
