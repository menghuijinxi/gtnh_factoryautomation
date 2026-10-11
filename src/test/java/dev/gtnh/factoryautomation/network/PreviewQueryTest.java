package dev.gtnh.factoryautomation.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import dev.gtnh.factoryautomation.upgrade.BlockPos;
import dev.gtnh.factoryautomation.upgrade.UpgradeFailure;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class PreviewQueryTest {

    private final BlockPos target = new BlockPos(-12, 120, 35);
    private final PreviewQuery query = new PreviewQuery();

    private PreviewResponse response(PreviewRequest request) {
        PreviewResponse response = new PreviewResponse();
        response.id = request.id;
        response.dimension = request.dimension;
        response.position = request.position;
        response.flags = request.flags;
        response.slot = request.slot;
        response.chainRadius = request.chainRadius;
        response.penetration = request.penetration;
        response.failure = UpgradeFailure.READY;
        return response;
    }

    @Test
    public void currentTargetAcceptsServerMaterialCounts() {
        PreviewResponse reply = response(query.request(0, target, 11, 2));
        assertTrue(query.accepts(reply, 0, target, 11, 2));
    }

    @Test
    public void lateReplyCannotReplaceNewerInventoryQuery() {
        PreviewResponse old = response(query.request(0, target, 11, 2));
        PreviewResponse current = response(query.request(0, target, 11, 2));
        assertFalse(query.accepts(old, 0, target, 11, 2));
        assertTrue(query.accepts(current, 0, target, 11, 2));
    }

    @Test
    public void changingAimModeScopeSlotOrDimensionRejectsOldReply() {
        PreviewResponse reply = response(query.request(0, target, 11, 2));
        assertFalse(query.accepts(reply, 0, new BlockPos(-13, 120, 35), 11, 2));
        assertFalse(query.accepts(reply, 0, target, 15, 2));
        assertFalse(query.accepts(reply, 0, target, 3, 2));
        assertFalse(query.accepts(reply, 0, target, 11, 3));
        assertFalse(query.accepts(reply, -1, target, 11, 2));
    }

    @Test
    public void leavingWorldOrHidingPreviewInvalidatesInFlightReply() {
        PreviewResponse reply = response(query.request(0, target, 11, 2));
        query.clear();
        assertFalse(query.accepts(reply, 0, target, 11, 2));
        PreviewResponse later = response(query.request(0, target, 11, 2));
        assertTrue(later.id != reply.id);
        assertFalse(query.accepts(reply, 0, target, 11, 2));
    }

    @Test
    public void responseCannotSubstituteDifferentCoordinatesOrSettings() {
        PreviewResponse reply = response(query.request(0, target, 11, 2));
        reply.position = new BlockPos(0, 120, 0);
        assertFalse(query.accepts(reply, 0, target, 11, 2));
        reply.position = target;
        reply.flags = 15;
        assertFalse(query.accepts(reply, 0, target, 11, 2));
    }

    @Test
    public void requestRoundTripPreservesNegativeCoordinatesAndToolSettings() {
        PreviewRequest request = query.request(-1, target, 15, 8, 8);
        ByteBuf buffer = Unpooled.buffer();
        try {
            request.toBytes(buffer);
            PreviewRequest restored = new PreviewRequest();
            restored.fromBytes(buffer);
            assertEquals(request.id, restored.id);
            assertEquals(-1, restored.dimension);
            assertEquals(target, restored.position);
            assertEquals(15, restored.flags);
            assertEquals(8, restored.slot);
            assertEquals(8, restored.chainRadius);
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void materialResponseRoundTripKeepsCountsAboveByteRangeAndFailure() {
        PreviewResponse reply = response(query.request(0, target, 11, 2, 3));
        reply.required = 512;
        reply.available = 300;
        reply.failure = UpgradeFailure.MATERIAL_ERROR;
        ByteBuf buffer = Unpooled.buffer();
        try {
            reply.toBytes(buffer);
            PreviewResponse restored = new PreviewResponse();
            restored.fromBytes(buffer);
            assertEquals(512, restored.required);
            assertEquals(300, restored.available);
            assertEquals(UpgradeFailure.MATERIAL_ERROR, restored.failure);
            assertEquals(3, restored.chainRadius);
            assertTrue(query.accepts(restored, 0, target, 11, 2, 3));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void changingRadiusRejectsOldAndSubstitutedMaterialResults() {
        PreviewResponse old = response(query.request(0, target, 11, 2, 1));
        assertFalse(query.accepts(old, 0, target, 11, 2, 2));
        PreviewResponse current = response(query.request(0, target, 11, 2, 2));
        assertFalse(query.accepts(old, 0, target, 11, 2, 2));
        assertTrue(query.accepts(current, 0, target, 11, 2, 2));
        current.chainRadius = 1;
        assertFalse(query.accepts(current, 0, target, 11, 2, 2));
    }

    @Test
    public void axisFlagSurvivesPacketsAndRejectsResultsFromPreviousAxis() {
        PreviewResponse old = response(query.request(0, target, 11, 2));
        PreviewRequest request = query.request(0, target, 11 | 16, 2);
        PreviewResponse current = response(request);
        assertFalse(query.accepts(old, 0, target, 11 | 16, 2));
        assertTrue(query.accepts(current, 0, target, 11 | 16, 2));
        ByteBuf buffer = Unpooled.buffer();
        try {
            request.toBytes(buffer);
            PreviewRequest decoded = new PreviewRequest();
            decoded.fromBytes(buffer);
            assertEquals(11 | 16, decoded.flags);
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void connectionFlagSurvivesPacketsAndInvalidatesVoltageOrAmperageReplies() {
        PreviewResponse old = response(query.request(0, target, 11 | 16, 2));
        PreviewRequest request = query.request(0, target, 11 | 32, 2);
        PreviewResponse current = response(request);
        assertFalse(query.accepts(old, 0, target, 11 | 32, 2));
        assertTrue(query.accepts(current, 0, target, 11 | 32, 2));
        ByteBuf buffer = Unpooled.buffer();
        try {
            current.toBytes(buffer);
            PreviewResponse decoded = new PreviewResponse();
            decoded.fromBytes(buffer);
            assertEquals(11 | 32, decoded.flags);
            assertTrue(query.accepts(decoded, 0, target, 11 | 32, 2));
        } finally {
            buffer.release();
        }
    }

    @Test
    public void penetrationRequestsAndResponsesRoundTripWithoutLosingOtherProperties() {
        PreviewRequest request = query.request(-1, target, 15, 8, 7, 32);
        PreviewResponse reply = response(request);
        reply.required = 512;
        reply.available = 300;
        ByteBuf buffer = Unpooled.buffer();
        try {
            request.toBytes(buffer);
            PreviewRequest decoded = new PreviewRequest();
            decoded.fromBytes(buffer);
            assertEquals(32, decoded.penetration);
            assertEquals(7, decoded.chainRadius);
            assertEquals(target, decoded.position);
            assertEquals(-1, decoded.dimension);
            assertEquals(0, buffer.readableBytes());
            buffer.clear();
            reply.toBytes(buffer);
            PreviewResponse restored = new PreviewResponse();
            restored.fromBytes(buffer);
            assertEquals(32, restored.penetration);
            assertEquals(512, restored.required);
            assertEquals(300, restored.available);
            assertTrue(query.accepts(restored, -1, target, 15, 8, 7, 32));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void changingPenetrationRejectsOldOrSubstitutedRepliesEvenAtTheSamePosition() {
        PreviewResponse old = response(query.request(0, target, 11, 2, 3, 1));
        assertFalse(query.accepts(old, 0, target, 11, 2, 3, 2));
        PreviewResponse current = response(query.request(0, target, 11, 2, 3, 2));
        assertFalse(query.accepts(old, 0, target, 11, 2, 3, 2));
        assertTrue(query.accepts(current, 0, target, 11, 2, 3, 2));
        current.penetration = 1;
        assertFalse(query.accepts(current, 0, target, 11, 2, 3, 2));
    }
}
