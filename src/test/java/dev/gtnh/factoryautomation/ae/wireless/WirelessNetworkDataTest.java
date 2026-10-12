package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class WirelessNetworkDataTest {

    @Test
    public void automaticSelectionKeepsCreationOrderAfterRenamingAndReloading() {
        WirelessNetworkData data = new WirelessNetworkData("test");
        UUID owner = UUID.randomUUID();
        NetworkDirectory.Entry first = data.directory()
            .create(owner);
        data.directory()
            .create(owner);
        data.directory()
            .rename(first.id, 99, "最早网络");
        NBTTagCompound tag = new NBTTagCompound();
        data.writeToNBT(tag);
        WirelessNetworkData loaded = new WirelessNetworkData("test");
        loaded.readFromNBT(tag);
        assertEquals(
            first.id,
            loaded.directory()
                .automatic(owner, true, entry -> true).id);
        assertEquals(
            2,
            loaded.directory()
                .entries()
                .size());
    }

    @Test
    public void worldIdentityNumbersNamesAndOwnersSurviveNbtRoundTrip() {
        WirelessNetworkData data = new WirelessNetworkData("test");
        UUID owner = UUID.randomUUID();
        NetworkDirectory.Entry entry = data.directory()
            .create(owner);
        data.directory()
            .rename(entry.id, 987, "Assembly");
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

    @Test
    public void sharedPointsSurviveSaveAndEmptyNumbersAreNotAutomaticallyRemoved() {
        WirelessNetworkData data = new WirelessNetworkData("test");
        UUID owner = UUID.randomUUID();
        NetworkDirectory.Entry entry = data.directory()
            .create(owner);
        NetworkDirectory.Entry offline = data.directory()
            .create(owner);
        data.directory()
            .track(entry.id, new NetworkDirectory.Location(0, 10, 64, 20));
        data.directory()
            .track(entry.id, new NetworkDirectory.Location(7, 30, 65, 40));
        NBTTagCompound tag = new NBTTagCompound();
        data.writeToNBT(tag);
        WirelessNetworkData loaded = new WirelessNetworkData("test");
        loaded.readFromNBT(tag);
        assertEquals(3, tag.getInteger("version"));
        assertEquals(
            2,
            loaded.directory()
                .pointCount(entry.id));
        assertFalse(
            loaded.directory()
                .delete(entry.id));
        assertNotNull(
            loaded.directory()
                .get(offline.id));
        assertTrue(
            loaded.directory()
                .delete(offline.id));
        loaded.writeToNBT(tag);
        data.readFromNBT(tag);
        assertNull(
            data.directory()
                .get(offline.id));
        assertEquals(
            2,
            data.directory()
                .pointCount(entry.id));
    }

    @Test
    public void legacyVersionOneDirectoryKeepsTheOriginalWorldAndBindingIdentity() {
        WirelessNetworkData data = new WirelessNetworkData("test");
        NetworkDirectory.Entry entry = data.directory()
            .create(UUID.randomUUID());
        NBTTagCompound tag = new NBTTagCompound();
        data.writeToNBT(tag);
        tag.setInteger("version", 1);
        tag.getTagList("networks", 10)
            .getCompoundTagAt(0)
            .removeTag("points");
        WirelessNetworkData loaded = new WirelessNetworkData("test");
        loaded.readFromNBT(tag);
        assertEquals(data.worldId(), loaded.worldId());
        assertEquals(
            entry.number,
            loaded.directory()
                .get(entry.id).number);
        assertTrue(
            loaded.directory()
                .track(entry.id, new NetworkDirectory.Location(0, 1, 64, 2)));
        assertFalse(
            loaded.directory()
                .delete(entry.id));
    }

    @Test
    public void mergeHistorySurvivesReloadEvenAfterDeletingTheOldDirectoryEntry() {
        WirelessNetworkData data = new WirelessNetworkData("test");
        NetworkDirectory.Entry previous = data.directory()
            .create(UUID.randomUUID());
        NetworkDirectory.Entry target = data.directory()
            .create(UUID.randomUUID());
        assertTrue(
            data.directory()
                .redirect(previous.id, target.id));
        assertTrue(
            data.directory()
                .delete(previous.id));
        NBTTagCompound tag = new NBTTagCompound();
        data.writeToNBT(tag);
        WirelessNetworkData loaded = new WirelessNetworkData("test");
        loaded.readFromNBT(tag);
        assertNull(
            loaded.directory()
                .get(previous.id));
        assertEquals(
            target.id,
            loaded.directory()
                .resolve(previous.id));
        assertEquals(data.worldId(), loaded.worldId());
        assertEquals(
            1,
            loaded.directory()
                .entries()
                .size());
    }
}
