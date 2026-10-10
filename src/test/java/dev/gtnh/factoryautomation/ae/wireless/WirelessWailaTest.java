package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class WirelessWailaTest {

    @Test
    public void energyReceiverDescriptionUsesActualRateWithoutImplyingChannelConsumption() {
        NBTTagCompound tag = WirelessWaila.describe(UUID.randomUUID(), null, "offline");
        WirelessWaila.describeEnergy(tag, 22.5);
        assertTrue(tag.getBoolean("energyReceiver"));
        assertEquals(22.5, tag.getDouble("transferRate"), 0);
        assertFalse(tag.getBoolean("channels"));
        assertFalse(tag.hasKey("owner"));
    }

    @Test
    public void accessPointDescriptionCarriesChannelCountsWithoutChangingOtherWirelessDevices() {
        NBTTagCompound tag = WirelessWaila.describe(null, null, "unconnected");
        assertFalse(tag.getBoolean("channels"));
        WirelessWaila.describeChannels(tag, new WirelessChannels.Usage(15, 32));
        assertTrue(tag.getBoolean("channels"));
        assertEquals(15, tag.getInteger("usedChannels"));
        assertEquals(32, tag.getInteger("totalChannels"));
        assertFalse(tag.hasKey("owner"));
    }

    @Test
    public void serverDescriptionUpdatesNumberAndChineseNameWithoutIncludingPrivateBindingData() {
        UUID id = UUID.randomUUID(), owner = UUID.randomUUID();
        NBTTagCompound first = WirelessWaila
            .describe(id, new NetworkDirectory.Entry(id, owner, 70000, "主生产网络"), "online");
        assertTrue(first.getBoolean("bound"));
        assertTrue(first.getBoolean("exists"));
        assertEquals(70000, first.getInteger("number"));
        assertEquals("主生产网络", first.getString("name"));
        assertEquals("online", first.getString("status"));
        assertFalse(first.hasKey("owner"));
        assertFalse(first.hasKey("boundBy"));
        NBTTagCompound renamed = WirelessWaila
            .describe(id, new NetworkDirectory.Entry(id, owner, 42, "矿石处理"), "no_channels");
        assertEquals(42, renamed.getInteger("number"));
        assertEquals("矿石处理", renamed.getString("name"));
        assertEquals("no_channels", renamed.getString("status"));
    }

    @Test
    public void unboundAndDeletedNetworksHaveDistinctDescriptions() {
        NBTTagCompound unbound = WirelessWaila.describe(null, null, "unbound");
        assertFalse(unbound.getBoolean("bound"));
        assertFalse(unbound.getBoolean("exists"));
        NBTTagCompound deleted = WirelessWaila.describe(UUID.randomUUID(), null, "missing");
        assertTrue(deleted.getBoolean("bound"));
        assertFalse(deleted.getBoolean("exists"));
        assertEquals(0, deleted.getInteger("number"));
        assertEquals("", deleted.getString("name"));
    }
}
