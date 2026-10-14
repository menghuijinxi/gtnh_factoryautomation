package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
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
    public void enlargedBlockLimitScansAnEntireLargeMachineAndRejectsOverflow() throws Exception {
        Set<BlockPos> group = new HashSet<>();
        for (int x = 0; x < 32; x++) {
            for (int y = 0; y < 32; y++) {
                for (int z = 0; z < 16; z++) group.add(new BlockPos(x, origin.y + y, z));
            }
        }
        assertEquals(UpgradeService.MAX_BLOCKS, group.size());
        assertEquals(
            group,
            new HashSet<>(
                ConnectedScan.scan(origin, access(group), UpgradeService.MAX_BLOCKS, UpgradeService.MAX_RADIUS)));
        group.add(new BlockPos(32, origin.y, 0));
        assertEquals(
            UpgradeFailure.TOO_LARGE,
            assertThrows(
                UpgradeException.class,
                () -> ConnectedScan
                    .scan(origin, access(group), UpgradeService.MAX_BLOCKS, UpgradeService.MAX_RADIUS)).failure);
    }

    @Test
    public void enlargedExtentIncludesDistantEdgesAndRejectsOverflow() throws Exception {
        Set<BlockPos> group = new HashSet<>();
        for (int offset = 0; offset <= UpgradeService.MAX_RADIUS; offset++) {
            group.add(new BlockPos(offset, origin.y, 0));
            group.add(new BlockPos(0, origin.y, -offset));
        }
        assertEquals(
            group,
            new HashSet<>(
                ConnectedScan.scan(origin, access(group), UpgradeService.MAX_BLOCKS, UpgradeService.MAX_RADIUS)));
        group.add(new BlockPos(UpgradeService.MAX_RADIUS + 1, origin.y, 0));
        assertEquals(
            UpgradeFailure.TOO_FAR,
            assertThrows(
                UpgradeException.class,
                () -> ConnectedScan
                    .scan(origin, access(group), UpgradeService.MAX_BLOCKS, UpgradeService.MAX_RADIUS)).failure);
    }

    @Test
    public void enlargedWorkBudgetScansLargeMachinesWithGaps() throws Exception {
        Set<BlockPos> group = new HashSet<>();
        for (int x = 0; x < 64; x++) {
            for (int z = 0; z < 64; z++) group.add(new BlockPos(x * 2, origin.y, z * 2));
        }
        int[] inspected = { 0 };
        ConnectedScan.Access recording = new ConnectedScan.Access() {

            @Override
            public boolean loaded(BlockPos p) {
                inspected[0]++;
                return true;
            }

            @Override
            public boolean matches(BlockPos p) {
                return group.contains(p);
            }
        };
        assertEquals(
            group,
            new HashSet<>(
                ConnectedScan.scan(origin, recording, UpgradeService.MAX_BLOCKS, UpgradeService.MAX_RADIUS, 2)));
        assertTrue(inspected[0] > 32768);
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

    @Test
    public void radiusTwoCrossesGapsAndContinuesFromEachMatchingBlock() throws Exception {
        Set<BlockPos> group = new HashSet<>(
            Arrays.asList(
                origin,
                new BlockPos(2, 64, 0),
                new BlockPos(4, 64, 0),
                new BlockPos(4, 66, 0),
                new BlockPos(4, 66, 2)));
        assertEquals(group, new HashSet<>(ConnectedScan.scan(origin, access(group), 20, 32, 2)));
        assertEquals(Arrays.asList(origin), ConnectedScan.scan(origin, access(group), 20, 32, 1));
    }

    @Test
    public void radiusUsesCenterDistanceAndDifferentBlocksCannotRelayTheChain() throws Exception {
        BlockPos diagonal = new BlockPos(1, 65, 0);
        Set<BlockPos> group = new HashSet<>(
            Arrays.asList(origin, diagonal, new BlockPos(-2, 65, 0), new BlockPos(4, 64, 0)));
        assertEquals(
            new HashSet<>(Arrays.asList(origin, diagonal)),
            new HashSet<>(ConnectedScan.scan(origin, access(group), 20, 32, 2)));
    }

    @Test
    public void maximumRadiusIncludesItsEdgeButDoesNotIncludeTheNextBlock() throws Exception {
        Set<BlockPos> group = new HashSet<>(Arrays.asList(origin, new BlockPos(8, 64, 0), new BlockPos(-9, 64, 0)));
        assertEquals(
            new HashSet<>(Arrays.asList(origin, new BlockPos(8, 64, 0))),
            new HashSet<>(ConnectedScan.scan(origin, access(group), 20, 32, 8)));
    }

    @Test
    public void widerLinksStillRejectEntireComponentsBeyondCountOrExtent() {
        Set<BlockPos> group = new HashSet<>(Arrays.asList(origin, new BlockPos(2, 64, 0), new BlockPos(4, 64, 0)));
        assertEquals(
            UpgradeFailure.TOO_LARGE,
            assertThrows(UpgradeException.class, () -> ConnectedScan.scan(origin, access(group), 2, 32, 2)).failure);
        assertEquals(
            UpgradeFailure.TOO_FAR,
            assertThrows(UpgradeException.class, () -> ConnectedScan.scan(origin, access(group), 20, 2, 2)).failure);
    }

    @Test
    public void overlappingNeighborhoodsQueryEachPositionOnlyOnce() throws Exception {
        Map<BlockPos, Integer> calls = new HashMap<>();
        Set<BlockPos> group = new HashSet<>(Arrays.asList(origin, new BlockPos(2, 64, 0), new BlockPos(2, 66, 0)));
        ConnectedScan.Access recording = new ConnectedScan.Access() {

            @Override
            public boolean loaded(BlockPos p) {
                calls.put(p, calls.getOrDefault(p, 0) + 1);
                return true;
            }

            @Override
            public boolean matches(BlockPos p) {
                return group.contains(p);
            }
        };
        assertEquals(group, new HashSet<>(ConnectedScan.scan(origin, recording, 20, 32, 2)));
        for (int count : calls.values()) assertEquals(1, count);
    }

    @Test
    public void gapSearchNeverReadsUnloadedPositions() {
        boolean[] queriedUnloaded = { false };
        ConnectedScan.Access chunks = new ConnectedScan.Access() {

            @Override
            public boolean loaded(BlockPos p) {
                return p.x != 2;
            }

            @Override
            public boolean matches(BlockPos p) {
                if (p.x == 2) queriedUnloaded[0] = true;
                return p.equals(origin);
            }
        };
        assertEquals(
            UpgradeFailure.UNLOADED,
            assertThrows(UpgradeException.class, () -> ConnectedScan.scan(origin, chunks, 20, 32, 2)).failure);
        assertFalse(queriedUnloaded[0]);
    }

    @Test
    public void sparseWideSearchStopsAtWorkBudgetWithoutReturningPartialSelection() {
        int[] inspected = { 0 };
        ConnectedScan.Access sparse = new ConnectedScan.Access() {

            @Override
            public boolean loaded(BlockPos p) {
                inspected[0]++;
                return true;
            }

            @Override
            public boolean matches(BlockPos p) {
                return p.x % 8 == 0 && p.y % 8 == 0 && p.z % 8 == 0 && p.within(origin, 64);
            }
        };
        assertEquals(
            UpgradeFailure.SCAN_LIMIT,
            assertThrows(
                UpgradeException.class,
                () -> ConnectedScan
                    .scan(origin, sparse, UpgradeService.MAX_BLOCKS, UpgradeService.MAX_RADIUS, 8)).failure);
        assertEquals(ConnectedScan.MAX_SCAN_POSITIONS, inspected[0]);
    }

    @Test
    public void unboundedOrInvalidLinkRadiusIsRejected() {
        assertThrows(
            IllegalArgumentException.class,
            () -> ConnectedScan.scan(origin, access(new HashSet<>()), 20, 32, 0));
        assertThrows(
            IllegalArgumentException.class,
            () -> ConnectedScan.scan(origin, access(new HashSet<>()), 20, 32, 9));
    }
}
