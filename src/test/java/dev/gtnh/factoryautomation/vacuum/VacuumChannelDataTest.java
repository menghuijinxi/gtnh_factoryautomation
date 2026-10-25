package dev.gtnh.factoryautomation.vacuum;

import static org.junit.Assert.*;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.ae.wireless.WirelessNetworkData;
import dev.gtnh.factoryautomation.network.WirelessSnapshot;
import io.netty.buffer.Unpooled;

public class VacuumChannelDataTest {

    @Test
    public void sameDisplayNumberNeverSharesAeIdentityOrWorld() {
        WirelessNetworkData ae = new WirelessNetworkData("ae");
        VacuumNetworkData vacuum = new VacuumNetworkData("vacuum");
        UUID owner = UUID.randomUUID();
        NetworkDirectory.Entry aeEntry = ae.directory()
            .create(owner);
        NetworkDirectory.Entry vacuumEntry = vacuum.directory()
            .create(owner);
        assertEquals(aeEntry.number, vacuumEntry.number);
        assertNotEquals(aeEntry.id, vacuumEntry.id);
        assertNotEquals(ae.worldId(), vacuum.worldId());
        assertNull(
            ae.directory()
                .get(vacuumEntry.id));
        assertNull(
            vacuum.directory()
                .get(aeEntry.id));
        assertTrue(
            vacuum.directory()
                .rename(vacuumEntry.id, 42, "芯片装配"));
        NBTTagCompound saved = new NBTTagCompound();
        vacuum.writeToNBT(saved);
        VacuumNetworkData restored = new VacuumNetworkData("vacuum");
        restored.readFromNBT(saved);
        assertEquals(vacuum.worldId(), restored.worldId());
        assertEquals(
            "芯片装配",
            restored.directory()
                .get(vacuumEntry.id).name);
        assertEquals(
            42,
            restored.directory()
                .get(vacuumEntry.id).number);
        assertEquals(
            1,
            ae.directory()
                .get(aeEntry.id).number);
    }

    @Test
    public void deletedChannelCannotRebindByReusedNumberAfterSave() {
        VacuumNetworkData data = new VacuumNetworkData("vacuum");
        UUID owner = UUID.randomUUID();
        NetworkDirectory.Entry old = data.directory()
            .create(owner);
        assertTrue(
            data.directory()
                .delete(old.id));
        NetworkDirectory.Entry next = data.directory()
            .create(owner);
        assertTrue(
            data.directory()
                .rename(next.id, old.number, "新频道"));
        NBTTagCompound saved = new NBTTagCompound();
        data.writeToNBT(saved);
        data.readFromNBT(saved);
        assertNull(
            data.directory()
                .resolve(old.id));
        assertEquals(
            next.id,
            data.directory()
                .resolve(next.id));
        WirelessVacuumBinding binding = new WirelessVacuumBinding(null);
        NBTTagCompound state = new NBTTagCompound();
        NBTTagCompound identity = new NBTTagCompound();
        identity.setString("network", old.id.toString());
        identity.setString(
            "world",
            data.worldId()
                .toString());
        state.setTag(WirelessVacuumBinding.TAG, identity);
        binding.load(state);
        NBTTagCompound roundTrip = new NBTTagCompound();
        binding.save(roundTrip);
        assertEquals(state, roundTrip);
        assertEquals(old.id, binding.network());
        assertFalse(roundTrip.hasKey("factoryWireless"));
    }

    @Test
    public void selectorModeSurvivesTheActualPacketCodec() {
        WirelessSnapshot source = new WirelessSnapshot();
        source.vacuum = true;
        source.vacuumColor = 15;
        source.catalog = true;
        source.window = 19;
        source.number = 42;
        source.name = "芯片频道";
        source.rows.add(
            new WirelessSnapshot.Row(
                42,
                source.name,
                UUID.randomUUID()
                    .toString(),
                "available",
                0,
                0,
                true));
        var buffer = Unpooled.buffer();
        try {
            source.toBytes(buffer);
            WirelessSnapshot decoded = new WirelessSnapshot();
            decoded.fromBytes(buffer);
            assertTrue(decoded.vacuum);
            assertEquals(15, decoded.vacuumColor);
            assertFalse(decoded.accessPoint);
            assertEquals(source.name, decoded.rows.get(0).name);
            assertTrue(decoded.rows.get(0).canDelete);
            assertEquals(19, decoded.window);
        } finally {
            buffer.release();
        }
    }

    @Test
    public void colorListsStaySeparateThroughUnloadAndSaveAndAllowAnExplicitSharedChannel() {
        VacuumNetworkData data = new VacuumNetworkData("vacuum");
        UUID owner = UUID.randomUUID();
        UUID blue = data.directory()
            .create(owner).id;
        UUID red = data.directory()
            .create(owner).id;
        UUID unpainted = data.directory()
            .create(owner).id;
        data.registerColor(blue, 4);
        data.registerColor(red, 5);
        data.registerColor(unpainted, -1);
        assertEquals(
            blue,
            data.visibleEntries(4)
                .get(0).id);
        assertEquals(
            1,
            data.visibleEntries(4)
                .size());
        assertEquals(
            red,
            data.visibleEntries(5)
                .get(0).id);
        assertEquals(
            unpainted,
            data.visibleEntries(-1)
                .get(0).id);
        assertFalse(data.visible(blue, 5));
        assertFalse(data.visible(red, 4));
        assertFalse(data.visible(blue, -1));
        data.registerColor(blue, 5);
        assertEquals(
            2,
            data.visibleEntries(5)
                .size());
        assertEquals(
            1,
            data.visibleEntries(4)
                .size());
        NBTTagCompound saved = new NBTTagCompound();
        data.writeToNBT(saved);
        data = new VacuumNetworkData("restored");
        data.readFromNBT(saved);
        assertTrue(data.visible(blue, 4));
        assertTrue(data.visible(blue, 5));
        assertFalse(data.visible(red, 4));
        assertTrue(data.visible(unpainted, -1));
        assertFalse(data.visible(red, -2));
        assertFalse(data.visible(red, 16));
        assertTrue(
            data.directory()
                .delete(blue));
        assertFalse(data.visible(blue, 4));
    }

    @Test
    public void legacyChannelIsRegisteredByAnExistingPortWithoutChangingItsIdentity() {
        VacuumNetworkData data = new VacuumNetworkData("vacuum");
        UUID id = data.directory()
            .create(UUID.randomUUID()).id;
        NBTTagCompound saved = new NBTTagCompound();
        data.writeToNBT(saved);
        saved.removeTag("channelColors");
        data.readFromNBT(saved);
        assertTrue(data.visible(id, -1));
        assertFalse(data.visible(id, 4));
        data.registerColor(id, 4);
        assertTrue(data.visible(id, 4));
        assertFalse(data.visible(id, 5));
        assertEquals(
            id,
            data.directory()
                .resolve(id));
        for (int color = 0; color < 16; color++) data.registerColor(id, color);
        data.writeToNBT(saved);
        data.readFromNBT(saved);
        for (int color = 0; color < 16; color++) assertTrue(data.visible(id, color));
    }
}
