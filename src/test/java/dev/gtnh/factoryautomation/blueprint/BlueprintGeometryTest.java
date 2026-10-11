package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

import dev.gtnh.factoryautomation.upgrade.BlockPos;

public class BlueprintGeometryTest {

    @Test
    public void reversedCornersIncludeBothEndpointsAndEachPositionOnce() {
        List<BlockPos> positions = BlueprintGeometry.region(new BlockPos(2, 4, -2), new BlockPos(0, 3, -4));
        assertEquals(18, positions.size());
        assertEquals(18, new HashSet<>(positions).size());
        assertTrue(positions.contains(new BlockPos(2, 4, -2)));
        assertTrue(positions.contains(new BlockPos(0, 3, -4)));
    }

    @Test
    public void singleCornerAndIntegerBoundaryTerminate() {
        BlockPos corner = new BlockPos(Integer.MAX_VALUE, 20, Integer.MIN_VALUE);
        assertEquals(java.util.Collections.singletonList(corner), BlueprintGeometry.region(corner, corner));
    }

    @Test
    public void largeVolumeAndLongThinRegionsAreRejectedBeforeAllocation() {
        assertThrows(
            IllegalArgumentException.class,
            () -> BlueprintGeometry.region(new BlockPos(0, 0, 0), new BlockPos(63, 63, 64)));
        assertThrows(
            IllegalArgumentException.class,
            () -> BlueprintGeometry.region(new BlockPos(0, 0, 0), new BlockPos(BlueprintGeometry.MAX_EDGE, 0, 0)));
        assertThrows(
            IllegalArgumentException.class,
            () -> BlueprintGeometry
                .region(new BlockPos(Integer.MIN_VALUE, 0, 0), new BlockPos(Integer.MAX_VALUE, 0, 0)));
    }

    @Test
    public void largeMachinesAndFullLimitRegionsFitWithoutTruncation() {
        List<BlockPos> cube = BlueprintGeometry.region(new BlockPos(0, 0, 0), new BlockPos(31, 31, 31));
        assertEquals(32768, cube.size());
        List<BlockPos> maximum = BlueprintGeometry.region(new BlockPos(-255, 0, 0), new BlockPos(256, 31, 15));
        assertEquals(BlueprintGeometry.MAX_CELLS, maximum.size());
        assertEquals(new BlockPos(-255, 0, 0), maximum.get(0));
        assertEquals(new BlockPos(256, 31, 15), maximum.get(maximum.size() - 1));
    }

    @Test
    public void rotationKeepsHeightAndRotatesBothCoordinatesAndFacing() {
        BlockPos relative = new BlockPos(3, 2, -1);
        assertEquals(new BlockPos(1, 2, 3), BlueprintGeometry.rotate(relative, 1));
        assertEquals(relative, BlueprintGeometry.rotate(relative, 4));
        assertEquals(relative, BlueprintGeometry.rotate(BlueprintGeometry.rotate(relative, 3), 1));
        assertEquals(new BlockPos(11, 22, 33), BlueprintGeometry.place(relative, new BlockPos(10, 20, 30), 1));
        assertEquals(5, BlueprintGeometry.facing(2, 1));
        assertEquals(2, BlueprintGeometry.facing(5, -1));
        assertEquals(1, BlueprintGeometry.facing(1, 3));
    }

    @Test
    public void projectionUsesHorizontalPlayerFrontRatherThanTheLookedAtBlock() {
        assertEquals(new BlockPos(0, 64, 4), BlueprintGeometry.inFront(0.5, 64.1, 0.5, 0, 0, 0, 0));
        assertEquals(new BlockPos(-4, 64, 0), BlueprintGeometry.inFront(0.5, 64.1, 0.5, 90, 0, 0, 0));
        assertEquals(new BlockPos(2, 67, 6), BlueprintGeometry.inFront(0.5, 64.1, 0.5, 0, 2, 3, 2));
    }

    @Test
    public void everySavedHorizontalFrontFacesPlayerAndRotatesTheWholeStructure() {
        int[] sides = { 2, 5, 3, 4 };
        BlockPos[] rear = { new BlockPos(0, 0, 1), new BlockPos(-1, 0, 0), new BlockPos(0, 0, -1),
            new BlockPos(1, 0, 0) };
        for (int saved = 0; saved < 4; saved++) for (int viewing = 0; viewing < 4; viewing++) {
            int turns = BlueprintGeometry.rotationTowardPlayer(sides[saved], viewing * 90, 0);
            assertEquals(sides[viewing], BlueprintGeometry.facing(sides[saved], turns));
            // The rear of the machine stays beyond its controller, away from the player.
            assertEquals(rear[viewing], BlueprintGeometry.rotate(rear[saved], turns));
        }
    }

    @Test
    public void playerFacingUsesCardinalBoundariesAndAcceptsWrappedYaw() {
        assertEquals(2, BlueprintGeometry.facingPlayer(44.9F));
        assertEquals(5, BlueprintGeometry.facingPlayer(45));
        assertEquals(4, BlueprintGeometry.facingPlayer(-90));
        assertEquals(3, BlueprintGeometry.facingPlayer(540));
        assertEquals(2, BlueprintGeometry.facingPlayer(-720));
    }

    @Test
    public void manualTurnsAreAppliedAfterAutomaticFacingAndVerticalFrontStaysVertical() {
        int automatic = BlueprintGeometry.rotationTowardPlayer(5, 0, 0);
        assertEquals(Math.floorMod(automatic + 1, 4), BlueprintGeometry.rotationTowardPlayer(5, 0, 1));
        assertEquals(Math.floorMod(automatic - 1, 4), BlueprintGeometry.rotationTowardPlayer(5, 0, -1));
        assertEquals(automatic, BlueprintGeometry.rotationTowardPlayer(5, 0, 4));
        assertEquals(1, BlueprintGeometry.rotationTowardPlayer(1, 90, 1));
        assertEquals(1, BlueprintGeometry.facing(1, BlueprintGeometry.rotationTowardPlayer(1, 90, 1)));
    }

    @Test
    public void offsetOddAndEvenRectanglesKeepTheirCenterWhenRotated() {
        assertCenteredFootprint(new BlockPos(4, 2, -9), new BlockPos(6, 3, -5), false);
        assertCenteredFootprint(new BlockPos(-6, 2, -8), new BlockPos(-3, 3, -7), false);
        assertEquals(
            new BlockPos(7, 2, -8),
            BlueprintGeometry.rotate(new BlockPos(4, 2, -9), new BlockPos(10, 0, -14), 1));
    }

    @Test
    public void mixedOddEvenFootprintsSnapToGridWithoutDriftingOrMergingBlocks() {
        assertCenteredFootprint(new BlockPos(-6, 2, -8), new BlockPos(-3, 3, -6), true);
        assertCenteredFootprint(new BlockPos(3, 2, 5), new BlockPos(5, 3, 8), true);
    }

    @Test
    public void aSingleProjectedBlockStaysInPlaceAtEveryRotation() {
        BlockPos p = new BlockPos(-7, 5, 12), center = new BlockPos(-14, 0, 24);
        for (int turns = -4; turns <= 8; turns++) assertEquals(p, BlueprintGeometry.rotate(p, center, turns));
    }

    private static void assertCenteredFootprint(BlockPos min, BlockPos max, boolean snap) {
        List<BlockPos> positions = BlueprintGeometry.region(min, max);
        BlockPos center = new BlockPos(min.x + max.x, 0, min.z + max.z);
        BlockPos anchor = new BlockPos(-100, 64, 200);
        for (int turns = 0; turns <= 8; turns++) {
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            Set<BlockPos> rotated = new HashSet<>();
            for (BlockPos original : positions) {
                BlockPos p = BlueprintGeometry.place(original, anchor, turns, center);
                assertEquals(original.y + anchor.y, p.y);
                assertTrue(rotated.add(p));
                minX = Math.min(minX, p.x);
                maxX = Math.max(maxX, p.x);
                minZ = Math.min(minZ, p.z);
                maxZ = Math.max(maxZ, p.z);
                if (turns % 4 == 0) assertEquals(BlueprintGeometry.place(original, anchor, 0), p);
            }
            assertEquals(positions.size(), rotated.size());
            assertEquals(center.x + 2 * anchor.x, minX + maxX, snap ? 1 : 0);
            assertEquals(center.z + 2 * anchor.z, minZ + maxZ, snap ? 1 : 0);
            assertEquals((turns % 2 == 0 ? max.x - min.x : max.z - min.z) + 1, maxX - minX + 1);
            assertEquals((turns % 2 == 0 ? max.z - min.z : max.x - min.x) + 1, maxZ - minZ + 1);
        }
    }
}
