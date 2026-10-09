package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class WirelessNetworkDataTest {

    @Test
    public void worldIdentityNumbersNamesAndOwnersSurviveNbtRoundTrip() {
        WirelessNetworkData data = new WirelessNetworkData("test");
        UUID owner = UUID.randomUUID();
        NetworkDirectory.Entry entry = data.directory()
            .create(owner);
        data.directory()
            .rename(entry.id, owner, 987, "Assembly");
        NBTTagCompound tag = new NBTTagCompound();
        data.writeToNBT(tag);
        WirelessNetworkData loaded = new WirelessNetworkData("test");
        loaded.readFromNBT(tag);
        assertEquals(data.worldId(), loaded.worldId());
        assertEquals(
            987,
            loaded.directory()
                .get(entry.id).number);
        assertEquals(
            "Assembly",
            loaded.directory()
                .get(entry.id).name);
        assertEquals(
            owner,
            loaded.directory()
                .get(entry.id).owner);
        assertNotEquals(data.worldId(), new WirelessNetworkData("other").worldId());
    }
}
