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
        WirelessRequest catalog = new WirelessRequest();
        catalog.action = WirelessRequest.CATALOG;
        assertSame(bind, WirelessRequest.coalesce(bind, catalog));
        assertSame(catalog, WirelessRequest.coalesce(list, catalog));
    }

    @Test
    public void returningToHatchUsesCurrentWindowWithoutClientSuppliedCoordinates() {
        for (int action : new int[] { WirelessRequest.RETURN_HATCH, WirelessRequest.OPEN_SELECTOR }) {
            WirelessRequest original = new WirelessRequest(9, action, 0, "", "", 0, "");
            ByteBuf buffer = Unpooled.buffer();
            try {
                original.toBytes(buffer);
                WirelessRequest loaded = new WirelessRequest();
                loaded.fromBytes(buffer);
                assertEquals(9, loaded.window);
                assertEquals(action, loaded.action);
                assertTrue(loaded.network.isEmpty());
                assertSame(original, WirelessRequest.coalesce(original, new WirelessRequest()));
            } finally {
                buffer.release();
            }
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
        original.accessPoints = 2;
        original.loadedPoints = 1;
        original.usedChannels = 12;
        original.totalChannels = 32;
        original.energyReceiver = true;
        original.transferRate = 512.25;
        original.rows
            .add(new WirelessSnapshot.Row(65536, "main", original.network, "offline", 2, 1, false, true, 12, 64));
        original.rows.add(
            new WirelessSnapshot.Row(
                70000,
                "待删除",
                java.util.UUID.randomUUID()
                    .toString(),
                "offline",
                0,
                0,
                true));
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
            assertEquals(2, loaded.rows.size());
            assertEquals("main", loaded.rows.get(0).name);
            assertEquals(2, loaded.accessPoints);
            assertEquals(1, loaded.loadedPoints);
            assertEquals(12, loaded.usedChannels);
            assertEquals(32, loaded.totalChannels);
            assertTrue(loaded.energyReceiver);
            assertEquals(512.25, loaded.transferRate, 0);
            assertEquals(12, loaded.rows.get(0).usedChannels);
            assertEquals(64, loaded.rows.get(0).totalChannels);
            assertEquals(0, loaded.rows.get(1).usedChannels);
            assertEquals(0, loaded.rows.get(1).totalChannels);
            assertFalse(buffer.isReadable());
            assertEquals(2, loaded.rows.get(0).accessPoints);
            assertEquals(1, loaded.rows.get(0).loadedPoints);
            assertFalse(loaded.rows.get(0).canDelete);
            assertTrue(loaded.rows.get(0).canJoin);
            assertTrue(loaded.rows.get(1).canDelete);
            assertFalse(loaded.rows.get(1).canJoin);
            assertEquals("待删除", loaded.rows.get(1).name);
        } finally {
            buffer.release();
        }
    }

    @Test
    public void catalogPacketCarriesABoundedBatchBeyondTheSixDisplayedRows() {
        WirelessSnapshot original = new WirelessSnapshot();
        original.catalog = true;
        original.page = 2;
        original.total = 500;
        for (int i = 0; i < WirelessSnapshot.CATALOG_PAGE_SIZE; i++)
            original.rows.add(new WirelessSnapshot.Row(257 + i, "编号" + i, "network" + i, "online"));
        ByteBuf buffer = Unpooled.buffer();
        try {
            original.toBytes(buffer);
            WirelessSnapshot loaded = new WirelessSnapshot();
            loaded.fromBytes(buffer);
            assertTrue(loaded.catalog);
            assertEquals(128, loaded.rows.size());
            assertEquals(2, loaded.page);
            assertEquals(500, loaded.total);
            assertEquals("编号127", loaded.rows.get(127).name);
        } finally {
            buffer.release();
        }
    }

    @Test
    public void deletionAndSharedNumberJoinCarryUuidAndCannotBeOverwrittenByPeriodicRefresh() {
        String id = java.util.UUID.randomUUID()
            .toString();
        for (int action : new int[] { WirelessRequest.DELETE, WirelessRequest.JOIN }) {
            WirelessRequest mutation = new WirelessRequest(11, action, 0, "中文搜索", id, 0, "");
            ByteBuf buffer = Unpooled.buffer();
            try {
                mutation.toBytes(buffer);
                WirelessRequest loaded = new WirelessRequest();
                loaded.fromBytes(buffer);
                assertEquals(id, loaded.network);
                assertEquals(action, loaded.action);
                assertEquals(11, loaded.window);
                assertEquals("中文搜索", loaded.search);
                assertSame(mutation, WirelessRequest.coalesce(mutation, new WirelessRequest()));
            } finally {
                buffer.release();
            }
        }
    }
}
