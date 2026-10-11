package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraft.util.StringTranslate;

import org.junit.Test;

import mcp.mobius.waila.api.IWailaDataAccessor;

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

    @Test
    public void renderedInformationKeepsNumberAndChineseNameOnOneLine() throws Exception {
        Field localized = StatCollector.class.getDeclaredField("localizedName");
        localized.setAccessible(true);
        Field table = StringTranslate.class.getDeclaredField("languageList");
        table.setAccessible(true);
        Map<String, String> language = (Map<String, String>) table.get(localized.get(null));
        Map<String, String> previous = new HashMap<>(language);
        try {
            language.put("factoryautomation.wireless.waila_network", "网络编号：%s");
            UUID id = UUID.randomUUID(), owner = UUID.randomUUID();
            NBTTagCompound nbt = new NBTTagCompound();
            IWailaDataAccessor accessor = (IWailaDataAccessor) Proxy.newProxyInstance(
                IWailaDataAccessor.class.getClassLoader(),
                new Class<?>[] { IWailaDataAccessor.class },
                (proxy, method, arguments) -> method.getName()
                    .equals("getNBTData") ? nbt : null);
            WirelessWaila provider = new WirelessWaila();
            for (String name : new String[] { "矿石处理二号", "", "主网络" }) {
                nbt.setTag(
                    WirelessWaila.TAG,
                    WirelessWaila.describe(id, new NetworkDirectory.Entry(id, owner, 5, name), "online"));
                List<String> lines = provider.getWailaBody(null, new ArrayList<>(), accessor, null);
                assertTrue(
                    lines.get(0)
                        .contains("网络编号：#5" + (name.isEmpty() ? "" : "  " + name)));
                assertEquals(2, lines.size()); // Binding description followed by its status, without a name row.
            }
        } finally {
            language.clear();
            language.putAll(previous);
        }
    }
}
