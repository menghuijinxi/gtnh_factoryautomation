package dev.gtnh.factoryautomation.ae.diagnostic;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.List;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.Test;

import appeng.api.util.DimensionalCoord;
import appeng.client.render.highlighter.BlockPosHighlighter;
import dev.gtnh.factoryautomation.client.StorageDiagnosticHighlight;
import dev.gtnh.factoryautomation.network.StorageDiagnosticNetwork;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class StorageDiagnosticHighlightTest {

    @Test
    public void coordinatesDeduplicateTheSameCableHostAndPreserveOtherDimensions() {
        NBTTagList members = new NBTTagList();
        members.appendTag(StorageDiagnostics.location(-3, 64, 9, 0));
        members.appendTag(StorageDiagnostics.location(-3, 64, 9, 0));
        members.appendTag(StorageDiagnostics.location(-3, 64, 9, 1));
        List<DimensionalCoord> coordinates = StorageDiagnosticHighlight.coordinates(members);
        assertEquals(2, coordinates.size());
        assertEquals(
            0,
            coordinates.get(0)
                .getDimension());
        assertEquals(
            1,
            coordinates.get(1)
                .getDimension());
        assertEquals(30_000, StorageDiagnosticHighlight.DURATION);
    }

    @Test
    public void pinnedAeHighlighterProvidesTheExpirationField() throws Exception {
        Field expiration = BlockPosHighlighter.class.getDeclaredField("expireHighlightTime");
        assertEquals(long.class, expiration.getType());
    }

    @Test
    public void packetKeepsCoordinatesGroupsAndWindowWithoutItemInventoryData() {
        NBTTagCompound report = new NBTTagCompound();
        report.setInteger("window", 25);
        NBTTagList rows = new NBTTagList();
        NBTTagCompound row = StorageDiagnostics.location(-312, 14, 65, -28);
        row.setInteger("side", 4);
        row.setString("reason", "network");
        row.setBoolean("wireless", true);
        rows.appendTag(row);
        report.setTag("rows", rows);
        ByteBuf buffer = Unpooled.buffer();
        try {
            new StorageDiagnosticNetwork.Snapshot(report).toBytes(buffer);
            StorageDiagnosticNetwork.Snapshot copy = new StorageDiagnosticNetwork.Snapshot();
            copy.fromBytes(buffer);
            assertEquals(report, copy.tag);
        } finally {
            buffer.release();
        }
    }

    @Test
    public void rejectsTruncatedAndOversizedPackets() {
        for (int length : new int[] { -1, 0, 1, StorageDiagnosticNetwork.MAX_BYTES + 1 }) {
            ByteBuf buffer = Unpooled.buffer();
            try {
                buffer.writeInt(length);
                assertThrows(
                    IllegalArgumentException.class,
                    () -> new StorageDiagnosticNetwork.Snapshot().fromBytes(buffer));
            } finally {
                buffer.release();
            }
        }
    }

    @Test
    public void diagnosticScreenDoesNotReuseBlueprintCraftingConfirmationId() {
        assertNotEquals(
            dev.gtnh.factoryautomation.blueprint.BlueprintCrafting.CONFIRM_GUI,
            dev.gtnh.factoryautomation.item.StorageDiagnosticItem.GUI);
    }

    @Test
    public void fullHighlightCatalogRoundTripsBeyondVanillaShortNbtPacketLimit() {
        NBTTagCompound report = new NBTTagCompound();
        NBTTagList positions = new NBTTagList();
        java.util.Random random = new java.util.Random(9823);
        for (int i = 0; i < StorageDiagnostics.MAX_ROWS; i++) positions.appendTag(
            StorageDiagnostics.location(random.nextInt(), random.nextInt(256), random.nextInt(), random.nextInt()));
        report.setTag("all", positions);
        ByteBuf buffer = Unpooled.buffer();
        try {
            new StorageDiagnosticNetwork.Snapshot(report).toBytes(buffer);
            StorageDiagnosticNetwork.Snapshot copy = new StorageDiagnosticNetwork.Snapshot();
            copy.fromBytes(buffer);
            assertEquals(report, copy.tag);
        } finally {
            buffer.release();
        }
    }
}
