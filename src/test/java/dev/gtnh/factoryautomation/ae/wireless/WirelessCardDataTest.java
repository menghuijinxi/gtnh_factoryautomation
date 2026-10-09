package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class WirelessCardDataTest {

    private final UUID world = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    private final UUID network = UUID.randomUUID();

    private NetworkDirectory.Entry entry(int number, String name) {
        return new NetworkDirectory.Entry(network, owner, number, name);
    }

    @Test
    public void savedCardHasNumberChineseNameAndNativeTooltipFields() {
        NBTTagCompound saved = WirelessCardData.save(world, entry(42, "主生产网络"));
        assertEquals(network.toString(), saved.getString("network"));
        assertEquals(world.toString(), saved.getString("world"));
        assertEquals(42, saved.getInteger("number"));
        assertEquals("主生产网络", saved.getString("name"));
        assertEquals("factoryautomation.wireless.select_network", saved.getString("tooltip"));
        assertEquals("#42  主生产网络", saved.getString("custom_name"));
        assertFalse("Numbered networks are not AE P2P frequencies", saved.hasKey("freq"));
    }

    @Test
    public void legacyCardGetsItsDescriptionWithoutChangingIdentityOrOtherData() {
        NBTTagCompound saved = new NBTTagCompound();
        saved.setString("network", network.toString());
        saved.setString("world", world.toString());
        saved.setString("other", "preserved");
        assertTrue(WirelessCardData.refresh(saved, world, entry(70000, "矿石处理")));
        assertEquals("#70000  矿石处理", saved.getString("custom_name"));
        assertEquals("preserved", saved.getString("other"));
        assertEquals(network.toString(), saved.getString("network"));
        assertEquals(world.toString(), saved.getString("world"));
        assertFalse(WirelessCardData.refresh(saved, world, entry(70000, "矿石处理")));
    }

    @Test
    public void renamingOrRenumberingUpdatesDisplayAndKeepsTheSameBinding() {
        NBTTagCompound saved = WirelessCardData.save(world, entry(42, "旧名称"));
        assertTrue(WirelessCardData.refresh(saved, world, entry(7, "新名称")));
        assertEquals("#7  新名称", saved.getString("custom_name"));
        assertEquals(network.toString(), saved.getString("network"));
    }

    @Test
    public void anotherWorldAnotherNetworkMissingOrCorruptIdentityCannotBeRelabeled() {
        NBTTagCompound saved = WirelessCardData.save(world, entry(42, "生产"));
        NBTTagCompound original = (NBTTagCompound) saved.copy();
        assertFalse(WirelessCardData.refresh(saved, UUID.randomUUID(), entry(5, "错误")));
        assertFalse(
            WirelessCardData.refresh(saved, world, new NetworkDirectory.Entry(UUID.randomUUID(), owner, 5, "错误")));
        assertFalse(WirelessCardData.refresh(saved, world, null));
        assertEquals(original, saved);
        saved.setString("network", "invalid");
        original = (NBTTagCompound) saved.copy();
        assertFalse(WirelessCardData.refresh(saved, world, entry(5, "错误")));
        assertEquals(original, saved);
    }

    @Test
    public void unnamedNetworkStillShowsTheWholeNumberAndNamesCannotInjectFormatting() {
        NBTTagCompound saved = WirelessCardData.save(world, entry(Integer.MAX_VALUE, ""));
        assertEquals("#2147483647", saved.getString("custom_name"));
        assertTrue(WirelessCardData.refresh(saved, world, entry(1, "\nAE\u00a7\r")));
        assertEquals("#1  AE", saved.getString("custom_name"));
    }
}
