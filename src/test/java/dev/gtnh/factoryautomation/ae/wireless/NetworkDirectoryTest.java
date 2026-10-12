package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.Test;

public class NetworkDirectoryTest {

    private final UUID owner = UUID.randomUUID();

    @Test
    public void unconnectedOrStillPathingPointsDoNotAllocateNumbers() {
        NetworkDirectory directory = new NetworkDirectory();
        for (int i = 0; i < 50; i++) assertNull(directory.automatic(owner, false, entry -> {
            fail("An unsettled point must not look up or allocate a number");
            return true;
        }));
        assertTrue(
            directory.entries()
                .isEmpty());
        assertEquals(1, directory.automatic(owner, true, entry -> false).number);
    }

    @Test
    public void automaticBindingSelectsFirstNumberOnSameGridRegardlessOfPlacer() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry elsewhere = directory.create(owner);
        NetworkDirectory.Entry first = directory.create(UUID.randomUUID());
        directory.create(owner);
        directory.rename(first.id, 99, "农场");
        NetworkDirectory.Entry selected = directory.automatic(owner, true, entry -> !entry.id.equals(elsewhere.id));
        assertEquals(first.id, selected.id);
        assertEquals("农场", selected.name);
        assertEquals(
            3,
            directory.entries()
                .size());
    }

    @Test
    public void offlineNumbersOnAnotherNetworkDoNotPreventNewNumber() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry foreign = directory.create(UUID.randomUUID());
        NetworkDirectory.Entry offline = directory.create(owner);
        NetworkDirectory.Entry created = directory.automatic(owner, true, entry -> false);
        assertEquals(owner, created.owner);
        assertNotEquals(offline.id, created.id);
        assertEquals(
            3,
            directory.entries()
                .size());
    }

    @Test
    public void automaticNumbersAreUniqueAndSkipManualNumbers() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry first = directory.create(owner);
        assertEquals(1, first.number);
        assertTrue(directory.rename(first.id, 2, "main"));
        NetworkDirectory.Entry second = directory.create(owner);
        assertEquals(3, second.number);
        assertNotEquals(first.id, second.id);
    }

    @Test
    public void renamingDoesNotInvalidateBindingsAndConflictsAreAtomic() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry first = directory.create(owner);
        NetworkDirectory.Entry second = directory.create(owner);
        UUID binding = first.id;
        assertTrue(directory.rename(first.id, 42, "Main"));
        assertEquals(42, directory.get(binding).number);
        assertFalse(directory.rename(first.id, second.number, "wrong"));
        assertEquals("Main", directory.get(binding).name);
        assertFalse(directory.rename(first.id, 0, "wrong"));
        assertFalse(directory.rename(first.id, -1, "wrong"));
        assertEquals(42, directory.get(binding).number);
    }

    @Test
    public void restoredDirectoryKeepsIdentitiesAndRejectsCorruptEntries() {
        NetworkDirectory directory = new NetworkDirectory();
        UUID id = UUID.randomUUID();
        assertTrue(directory.restore(new NetworkDirectory.Entry(id, owner, Integer.MAX_VALUE, "Saved")));
        assertFalse(directory.restore(new NetworkDirectory.Entry(UUID.randomUUID(), owner, Integer.MAX_VALUE, "Dup")));
        assertFalse(directory.restore(new NetworkDirectory.Entry(id, owner, 4, "Dup")));
        assertFalse(directory.restore(new NetworkDirectory.Entry(null, owner, 6, "Missing")));
        assertFalse(directory.restore(new NetworkDirectory.Entry(UUID.randomUUID(), null, 7, "Missing")));
        assertEquals(1, directory.create(owner).number);
        assertEquals("Saved", directory.get(id).name);
    }

    @Test
    public void searchMatchesNumbersAndNamesWithoutCaseAndSortsNumerically() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry a = directory.create(owner);
        NetworkDirectory.Entry b = directory.create(owner);
        directory.rename(a.id, 12, "Smelter");
        directory.rename(b.id, 2, "SMELTER B");
        List<NetworkDirectory.Entry> result = NetworkDirectory.search(directory.entries(), " smelt ");
        assertEquals(2, result.size());
        assertEquals(2, result.get(0).number);
        assertEquals(
            1,
            NetworkDirectory.search(directory.entries(), "12")
                .size());
        assertTrue(
            NetworkDirectory.search(directory.entries(), "missing")
                .isEmpty());
    }

    @Test
    public void labelsAndIdsHaveStrictBounds() {
        assertEquals("safe", NetworkDirectory.cleanName("\nsafe\u00a7\r"));
        assertEquals(
            48,
            NetworkDirectory.cleanName(new String(new char[80]).replace('\0', 'x'))
                .length());
        assertNull(NetworkDirectory.parseId("not-a-uuid"));
        assertNull(NetworkDirectory.parseId("1-1-1-1-1"));
        UUID id = UUID.randomUUID();
        assertEquals(id, NetworkDirectory.parseId(id.toString()));
    }

    @Test
    public void severalPhysicalPointsShareOneIdentityAndLastRemovalKeepsItsNumber() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry entry = directory.create(owner);
        NetworkDirectory.Location first = new NetworkDirectory.Location(0, 1, 64, 2);
        NetworkDirectory.Location second = new NetworkDirectory.Location(-1, 1, 64, 2);
        assertTrue(directory.track(entry.id, first));
        assertTrue(directory.track(entry.id, second));
        assertFalse(directory.track(entry.id, new NetworkDirectory.Location(0, 1, 64, 2)));
        assertEquals(2, directory.pointCount(entry.id));
        assertTrue(directory.untrack(first));
        assertTrue(directory.untrack(second));
        assertEquals(0, directory.pointCount(entry.id));
        assertSame(entry.id, directory.get(entry.id).id);
        assertFalse(directory.rename(directory.create(owner).id, entry.number, "occupied"));
    }

    @Test
    public void unusedNumberCanBeDeletedAndOldUuidCannotMatchItsReplacement() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry entry = directory.create(owner);
        NetworkDirectory.Location location = new NetworkDirectory.Location(0, 4, 64, 5);
        directory.track(entry.id, location);
        assertFalse(directory.delete(entry.id));
        directory.untrack(location);
        assertTrue(directory.delete(entry.id));
        assertNull(directory.get(entry.id));
        assertFalse(directory.delete(entry.id));
        NetworkDirectory.Entry replacement = directory.create(owner);
        assertTrue(directory.rename(replacement.id, entry.number, "reused display number"));
        assertNotEquals(entry.id, replacement.id);
        assertNull(directory.get(entry.id));
    }

    @Test
    public void rebindingPointKeepsBothNumbersAndUnloadedMembershipBlocksDeletion() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry old = directory.create(owner);
        NetworkDirectory.Entry target = directory.create(owner);
        NetworkDirectory.Location location = new NetworkDirectory.Location(0, 1, 2, 3);
        directory.track(old.id, location);
        assertTrue(directory.track(target.id, location));
        assertEquals(0, directory.pointCount(old.id));
        assertEquals(1, directory.pointCount(target.id));
        assertNotNull(directory.get(old.id));
        // There is no runtime node involved: persistent membership alone must prevent deletion.
        assertFalse(directory.delete(target.id));
        assertTrue(directory.delete(old.id));
        assertFalse(directory.track(UUID.randomUUID(), location));
        assertEquals(1, directory.pointCount(target.id));
    }

    @Test
    public void mergesResolveChainsAndKeepUnloadedBindingsAfterManualNumberDeletion() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry first = directory.create(owner);
        NetworkDirectory.Entry second = directory.create(owner);
        NetworkDirectory.Entry last = directory.create(owner);
        assertTrue(directory.redirect(first.id, second.id));
        assertTrue(directory.redirect(second.id, last.id));
        assertEquals(last.id, directory.resolve(first.id));
        assertEquals(last.id, directory.resolve(second.id));
        assertEquals(last.id, directory.automatic(owner, true, entry -> true).id);
        assertFalse(directory.track(first.id, new NetworkDirectory.Location(0, 1, 2, 3)));
        assertFalse(directory.redirect(last.id, first.id));
        assertTrue(directory.delete(first.id));
        assertEquals(last.id, directory.resolve(first.id));
        NetworkDirectory.Entry reused = directory.create(owner);
        assertTrue(directory.rename(reused.id, first.number, "新网络"));
        assertEquals(last.id, directory.resolve(first.id));
        assertTrue(directory.delete(last.id));
        assertNull(directory.resolve(first.id));
    }

    @Test
    public void remainingIncludingUnloadedPointsPreventGlobalMigration() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry first = directory.create(owner);
        NetworkDirectory.Entry second = directory.create(owner);
        directory.track(first.id, new NetworkDirectory.Location(7, 1, 2, 3));
        assertFalse(directory.redirect(first.id, second.id));
        assertEquals(first.id, directory.resolve(first.id));
    }

    @Test
    public void restoredMigrationsFlattenUnorderedChainsAndRejectCyclesAndOccupiedSources() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry first = directory.create(owner);
        NetworkDirectory.Entry second = directory.create(owner);
        NetworkDirectory.Entry third = directory.create(owner);
        Map<UUID, UUID> saved = new LinkedHashMap<>();
        saved.put(second.id, third.id);
        saved.put(first.id, second.id);
        directory.restoreRedirects(saved);
        assertEquals(third.id, directory.resolve(first.id));
        saved.put(third.id, first.id);
        directory.restoreRedirects(saved);
        assertEquals(first.id, directory.resolve(first.id));
        assertEquals(second.id, directory.resolve(second.id));
        directory.track(first.id, new NetworkDirectory.Location(0, 1, 2, 3));
        saved.clear();
        saved.put(first.id, third.id);
        saved.put(null, third.id);
        saved.put(second.id, null);
        directory.restoreRedirects(saved);
        assertEquals(first.id, directory.resolve(first.id));
        assertEquals(second.id, directory.resolve(second.id));
    }
}
