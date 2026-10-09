package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.util.List;
import java.util.UUID;

import org.junit.Test;

public class NetworkDirectoryTest {

    private final UUID owner = UUID.randomUUID();

    @Test
    public void automaticNumbersAreUniqueAndSkipManualNumbers() {
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry first = directory.create(owner);
        assertEquals(1, first.number);
        assertTrue(directory.rename(first.id, owner, 2, "main"));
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
        assertTrue(directory.rename(first.id, owner, 42, "Main"));
        assertEquals(42, directory.get(binding).number);
        assertFalse(directory.rename(first.id, owner, second.number, "wrong"));
        assertEquals("Main", directory.get(binding).name);
        assertFalse(directory.rename(first.id, UUID.randomUUID(), 99, "wrong"));
        assertFalse(directory.rename(first.id, owner, 0, "wrong"));
        assertFalse(directory.rename(first.id, owner, -1, "wrong"));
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
        directory.rename(a.id, owner, 12, "Smelter");
        directory.rename(b.id, owner, 2, "SMELTER B");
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
}
