package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import org.junit.Test;

import dev.gtnh.factoryautomation.network.WirelessRequest;
import dev.gtnh.factoryautomation.network.WirelessSnapshot;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class WirelessPacketsTest {

    @Test
    public void periodicListRefreshDoesNotOverwriteUserMutation() {
        WirelessRequest list = new WirelessRequest();
        WirelessRequest bind = new WirelessRequest();
        bind.action = WirelessRequest.BIND;
        assertSame(bind, WirelessRequest.coalesce(bind, list));
        assertSame(bind, WirelessRequest.coalesce(list, bind));
        assertSame(list, WirelessRequest.coalesce(null, list));
        WirelessRequest back = new WirelessRequest();
        back.action = WirelessRequest.RETURN_HATCH;
        assertSame(back, WirelessRequest.coalesce(back, list));
        assertSame(back, WirelessRequest.coalesce(bind, back));
    }

    @Test
    public void returningToHatchUsesCurrentWindowWithoutClientSuppliedCoordinates() {
        WirelessRequest original = new WirelessRequest(9, WirelessRequest.RETURN_HATCH, 0, "", "", 0, "");
        ByteBuf buffer = Unpooled.buffer();
        try {
            original.toBytes(buffer);
            WirelessRequest loaded = new WirelessRequest();
            loaded.fromBytes(buffer);
            assertEquals(9, loaded.window);
            assertEquals(WirelessRequest.RETURN_HATCH, loaded.action);
            assertTrue(loaded.network.isEmpty());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void requestKeepsWindowQueryAndFullIntegerNumber() {
        WirelessRequest original = new WirelessRequest(7, WirelessRequest.RENAME, 12, "smelt", "", 100000, "main");
        ByteBuf buffer = Unpooled.buffer();
        try {
            original.toBytes(buffer);
            WirelessRequest loaded = new WirelessRequest();
            loaded.fromBytes(buffer);
            assertEquals(7, loaded.window);
            assertEquals(100000, loaded.number);
            assertEquals("smelt", loaded.search);
            assertEquals("main", loaded.name);
            assertEquals(WirelessRequest.RENAME, loaded.action);
        } finally {
            buffer.release();
        }
    }

    @Test
    public void snapshotKeepsOfflineBindingsAndPageRows() {
        WirelessSnapshot original = new WirelessSnapshot();
        original.window = 8;
        original.number = 65536;
        original.network = java.util.UUID.randomUUID()
            .toString();
        original.status = "offline";
        original.total = 200;
        original.page = 15;
        original.rows.add(new WirelessSnapshot.Row(65536, "main", original.network, "offline"));
        ByteBuf buffer = Unpooled.buffer();
        try {
            original.toBytes(buffer);
            WirelessSnapshot loaded = new WirelessSnapshot();
            loaded.fromBytes(buffer);
            assertEquals(65536, loaded.number);
            assertEquals(original.network, loaded.network);
            assertEquals("offline", loaded.status);
            assertEquals(15, loaded.page);
            assertEquals(200, loaded.total);
            assertEquals(1, loaded.rows.size());
            assertEquals("main", loaded.rows.get(0).name);
        } finally {
            buffer.release();
        }
    }
}
