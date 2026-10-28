package dev.gtnh.factoryautomation.monitor;

import static org.junit.Assert.*;

import java.util.UUID;

import org.junit.Test;

public class MachineDirectoryTest {

    private static final MachineLocation POSITION = new MachineLocation(181, -17, 64, 32);

    @Test
    public void duplicateDiscoveryAndSleepReloadRetainIdentityAndPersistedOwnership() {
        MachineDirectory directory = new MachineDirectory();
        MachineDirectory.Entry first = directory.discover(POSITION, "type", "machine", "p:save:alice", false, 12);
        UUID id = first.id;
        directory.discover(POSITION, "type", "machine", "t:save:team", false, 14);
        assertEquals(
            1,
            directory.visible("p:save:alice")
                .size());
        assertTrue(
            directory.visible("t:save:team")
                .isEmpty());
        directory.dormant(POSITION.chunk());
        assertFalse(first.online);
        assertEquals(id, directory.discover(POSITION, "type", "machine", "p:save:other", false, 16).id);
        MachineDirectory restored = MachineDirectory.load(directory.save());
        assertFalse(restored.get(POSITION).online);
        assertEquals(id, restored.get(POSITION).id);
        assertEquals("p:save:alice", restored.get(POSITION).scope);
        assertEquals(16, restored.get(POSITION).lastSeen);
    }

    @Test
    public void personalJoinMigratesSleepingAssetsOnceAndTeamChangesDoNotStealThem() {
        MachineDirectory directory = new MachineDirectory();
        directory.discover(POSITION, "type", "machine", "p:save:alice", false, 0);
        directory.dormant(POSITION.chunk());
        directory.migratePersonal("p:save:alice", "t:save:a");
        directory.migratePersonal("p:save:alice", "t:save:a");
        directory.migratePersonal("p:save:alice", "t:save:b");
        assertEquals("t:save:a", directory.get(POSITION).scope);
        assertFalse(directory.get(POSITION).online);
        MachineLocation later = new MachineLocation(0, 12, 63, 7);
        directory.discover(later, "type", "machine", "p:save:alice", false, 0);
        directory.migratePersonal("p:save:alice", "t:save:b");
        assertEquals(
            1,
            directory.visible("t:save:a")
                .size());
        assertEquals(
            1,
            directory.visible("t:save:b")
                .size());
        assertTrue(
            directory.visible("p:save:alice")
                .isEmpty());
    }

    @Test
    public void actualReplacementGetsNewIdentityAndOwnerButMetaTypeChangeRetainsAsset() {
        MachineDirectory directory = new MachineDirectory();
        UUID first = directory.discover(POSITION, "type", "machine", "p:a", false, 0).id;
        assertEquals(first, directory.discover(POSITION, "upgraded", "machine2", "p:b", false, 1).id);
        assertEquals("p:a", directory.get(POSITION).scope);
        assertNotEquals(first, directory.discover(POSITION, "new", "replacement", "p:b", true, 2).id);
        assertTrue(
            directory.visible("p:a")
                .isEmpty());
        assertEquals(
            1,
            directory.visible("p:b")
                .size());
        directory.remove(POSITION);
        assertTrue(
            directory.chunk(POSITION.chunk())
                .isEmpty());
        assertTrue(
            directory.visible("p:b")
                .isEmpty());
    }

    @Test
    public void unknownOwnersAreNeverVisibleAndNegativeChunkCoordinatesRemainExact() {
        MachineDirectory directory = new MachineDirectory();
        directory.discover(POSITION, "type", "unknown", "", false, 0);
        assertTrue(
            directory.visible("")
                .isEmpty());
        assertEquals("181:-2:2", POSITION.chunk());
        assertEquals(POSITION, MachineLocation.load(POSITION.save()));
        directory.discover(POSITION, "type", "resolved", "p:save:alice", false, 3);
        assertEquals(
            1,
            directory.visible("p:save:alice")
                .size());
    }
}
