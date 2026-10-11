package dev.gtnh.factoryautomation.network;

import static org.junit.Assert.*;

import net.minecraft.item.ItemStack;

import org.junit.Test;

import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagSession;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class ToolBagNetworkTest {

    @Test
    public void signedCenterAndLastStorageSlotSurviveRequestEncoding() {
        for (int selected : new int[] { -1, 0, 53 }) {
            ToolBagRequest request = new ToolBagRequest(
                ToolBagRequest.SELECT,
                99,
                8,
                selected,
                "f176c7af-98a4-4d02-8c72-409b535d5314");
            ByteBuf buffer = Unpooled.buffer();
            request.toBytes(buffer);
            ToolBagRequest decoded = new ToolBagRequest();
            decoded.fromBytes(buffer);
            assertEquals(selected, decoded.selection);
            assertEquals(8, decoded.playerSlot);
            assertEquals(99, decoded.request);
            assertEquals(request.ticket, decoded.ticket);
            buffer.release();
        }
    }

    @Test
    public void openingSnapshotContainsStoredAndActualEquippedItemExactlyOnce() {
        ItemStack bag = ToolBagTestItems.bag();
        ToolBagContents contents = new ToolBagContents();
        contents.set(0, ToolBagTestItems.ordinary(7));
        contents.set(53, ToolBagTestItems.tool());
        contents.write(bag);
        ToolBagSession session = new ToolBagSession(bag, 4);
        ItemStack equipped = session.select(53, null);
        equipped.setItemDamage(19);
        ToolBagSnapshot snapshot = new ToolBagSnapshot(20, "test-ticket", 4, bag, session, equipped);
        ByteBuf buffer = Unpooled.buffer();
        snapshot.toBytes(buffer);
        ToolBagSnapshot decoded = new ToolBagSnapshot();
        decoded.fromBytes(buffer);
        assertEquals(7, decoded.items()[0].stackSize);
        assertEquals(19, decoded.items()[53].getItemDamage());
        assertNull(
            ToolBagContents.read(decoded.bag)
                .get(53));
        assertFalse(ToolBagSession.isEquipped(decoded.items()[53]));
        assertTrue(
            decoded.session()
                .owns(equipped));
        buffer.release();
    }

    @Test
    public void ticketCannotBeReplayedAgainstDifferentBagSlotContentsOrSession() {
        ItemStack bag = ToolBagTestItems.bag();
        ToolBagNetwork.WheelTicket ticket = new ToolBagNetwork.WheelTicket(2, bag, null);
        assertTrue(ticket.matches(2, bag, null));
        assertFalse(ticket.matches(3, bag, null));
        assertFalse(ticket.matches(2, ToolBagTestItems.bag(), null));
        assertFalse(ticket.matches(2, bag, new ToolBagSession(bag, 2)));
        new ToolBagContents().write(bag);
        assertFalse(ticket.matches(2, bag, null));
    }
}
