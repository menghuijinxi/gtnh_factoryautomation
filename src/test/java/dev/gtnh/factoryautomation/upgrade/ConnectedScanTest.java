package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class ConnectedScanTest {

    private final BlockPos origin = new BlockPos(0, 64, 0);

    private ConnectedScan.Access access(Set<BlockPos> matching) {
        return new ConnectedScan.Access() {

            @Override
            public boolean loaded(BlockPos p) {
                return true;
            }

            @Override
            public boolean matches(BlockPos p) {
                return matching.contains(p);
            }
        };
    }

    @Test
    public void followsAllSixFacesAndDeduplicatesLoops() throws Exception {
        Set<BlockPos> group = new HashSet<>(origin.neighbors());
        group.add(origin);
        assertEquals(group, new HashSet<>(ConnectedScan.scan(origin, access(group), 7, 2)));
    }

    @Test
    public void excludesDiagonalAndDisconnectedMatches() throws Exception {
        Set<BlockPos> group = new HashSet<>(Arrays.asList(origin, new BlockPos(1, 65, 0), new BlockPos(3, 64, 0)));
        assertEquals(Arrays.asList(origin), ConnectedScan.scan(origin, access(group), 20, 32));
    }

    @Test
    public void doesNotTraverseADifferentModel() throws Exception {
        Set<BlockPos> group = new HashSet<>(Arrays.asList(origin, new BlockPos(2, 64, 0)));
        assertEquals(
            1,
            ConnectedScan.scan(origin, access(group), 20, 32)
                .size());
    }

    @Test
    public void exactLimitSucceedsButLargerGroupFailsEntirely() throws Exception {
        Set<BlockPos> group = new HashSet<>(Arrays.asList(origin, new BlockPos(1, 64, 0)));
        assertEquals(
            2,
            ConnectedScan.scan(origin, access(group), 2, 32)
                .size());
        UpgradeException e = assertThrows(
            UpgradeException.class,
            () -> ConnectedScan.scan(origin, access(group), 1, 32));
        assertEquals(UpgradeFailure.TOO_LARGE, e.failure);
    }

    @Test
    public void unknownBoundaryFailsWithoutQueryingUnloadedBlock() {
        boolean[] queriedUnloaded = { false };
        ConnectedScan.Access chunks = new ConnectedScan.Access() {

            @Override
            public boolean loaded(BlockPos p) {
                return p.x != 1;
            }

            @Override
            public boolean matches(BlockPos p) {
                if (p.x == 1) queriedUnloaded[0] = true;
                return p.equals(origin);
            }
        };
        UpgradeException e = assertThrows(UpgradeException.class, () -> ConnectedScan.scan(origin, chunks, 20, 32));
        assertEquals(UpgradeFailure.UNLOADED, e.failure);
        assertFalse(queriedUnloaded[0]);
    }

    @Test
    public void matchingBeyondRadiusFailsInsteadOfTruncating() {
        Set<BlockPos> group = new HashSet<>(Arrays.asList(origin, new BlockPos(1, 64, 0)));
        UpgradeException e = assertThrows(
            UpgradeException.class,
            () -> ConnectedScan.scan(origin, access(group), 20, 0));
        assertEquals(UpgradeFailure.TOO_FAR, e.failure);
    }

    @Test
    public void emptySpaceBeyondRadiusIsNotAnError() throws Exception {
        assertEquals(
            Arrays.asList(origin),
            ConnectedScan.scan(origin, access(new HashSet<>(Arrays.asList(origin))), 20, 0));
    }
}
