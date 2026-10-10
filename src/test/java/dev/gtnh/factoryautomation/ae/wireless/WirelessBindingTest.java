package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class WirelessBindingTest {

    @Test
    public void standaloneDevicesReadExistingGtBindingsAndPreserveIdentityOnSave() {
        UUID network = UUID.randomUUID(), world = UUID.randomUUID(), owner = UUID.randomUUID();
        NBTTagCompound root = new NBTTagCompound();
        NBTTagCompound saved = new NBTTagCompound();
        saved.setString("network", network.toString());
        saved.setString("world", world.toString());
        saved.setString("boundBy", owner.toString());
        saved.setInteger("playerId", 123);
        root.setTag("factoryWireless", saved);
        root.setString("inventory", "native inventory data");
        WirelessBinding binding = new WirelessBinding((WirelessEndpoint) null);
        binding.load(root);
        assertEquals(network, binding.network());
        assertEquals(world, binding.world());
        assertEquals("offline", binding.status());
        NBTTagCompound output = (NBTTagCompound) root.copy();
        binding.save(output);
        assertEquals(root, output);
    }

    @Test
    public void invalidOrRemovedBindingsDoNotSurviveSavingOrTouchNativeInventory() {
        NBTTagCompound root = new NBTTagCompound();
        NBTTagCompound invalid = new NBTTagCompound();
        invalid.setString("network", "not a UUID");
        invalid.setString(
            "world",
            UUID.randomUUID()
                .toString());
        root.setTag("factoryWireless", invalid);
        root.setInteger("nativePriority", 42);
        WirelessBinding binding = new WirelessBinding((WirelessEndpoint) null);
        binding.load(root);
        assertNull(binding.network());
        binding.save(root);
        assertFalse(root.hasKey("factoryWireless"));
        assertEquals(42, root.getInteger("nativePriority"));
        assertEquals("unbound", binding.status());
    }
}
