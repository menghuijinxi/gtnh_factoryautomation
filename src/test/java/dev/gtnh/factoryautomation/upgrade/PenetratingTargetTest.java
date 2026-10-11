package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

import org.junit.Test;

import dev.gtnh.factoryautomation.item.ToolSettings;

public class PenetratingTargetTest {

    private final Scene scene = new Scene();
    private final Vec3 start = vector(0.5, 0.5, 0.5);
    private final Vec3 east = vector(1, 0, 0);

    private static Vec3 vector(double x, double y, double z) {
        return Vec3.createVectorHelper(x, y, z);
    }

    private MovingObjectPosition target(int layer) {
        return PenetratingTarget.trace(start, east, 4.5, layer, scene);
    }

    private static BlockPos position(MovingObjectPosition hit) {
        assertNotNull(hit);
        return new BlockPos(hit.blockX, hit.blockY, hit.blockZ);
    }

    @Test
    public void zeroKeepsTheFirstSurfaceWithoutExaminingHiddenUpgradeability() {
        scene.block(1, 0, 0, false);
        scene.block(2, 0, 0, true);
        assertEquals(new BlockPos(1, 0, 0), position(target(0)));
        assertEquals(0, scene.eligibilityQueries);
        assertFalse(scene.inspected.contains(new BlockPos(2, 0, 0)));
        assertEquals(4.5, PenetratingTarget.reach(4.5, 0), 0);
    }

    @Test
    public void firstLayerIgnoresSeveralObstructionsAndAirInsteadOfCountingMeters() {
        scene.block(1, 0, 0, false);
        scene.block(2, 0, 0, false);
        scene.block(4, 0, 0, false);
        scene.block(9, 0, 0, true);
        scene.block(10, 0, 0, true);
        assertEquals(new BlockPos(9, 0, 0), position(target(1)));
        assertFalse(scene.inspected.contains(new BlockPos(10, 0, 0)));
    }

    @Test
    public void secondLayerSkipsTheFirstUpgradeableBlockAndDoesNotCountTheSurface() {
        scene.block(1, 0, 0, true);
        scene.block(3, 0, 0, true);
        scene.block(4, 0, 0, false);
        scene.block(7, 0, 0, true);
        assertEquals(new BlockPos(1, 0, 0), position(target(0)));
        assertEquals(new BlockPos(3, 0, 0), position(target(1)));
        assertEquals(new BlockPos(7, 0, 0), position(target(2)));
        assertEquals(PenetratingTarget.reach(4.5, 1), PenetratingTarget.reach(4.5, 2), 0);
    }

    @Test
    public void missingRequestedLayerNeverFallsBackToAnEarlierTarget() {
        scene.block(1, 0, 0, false);
        scene.block(2, 0, 0, true);
        scene.block(3, 0, 0, false);
        assertNull(target(2));
    }

    @Test
    public void directionFiltersHighestOrLowestGradesBeforeCountingLayers() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(
                new UpgradeEntry("low", "test", 1, "T1"),
                new UpgradeEntry("middle", "test", 2, "T2"),
                new UpgradeEntry("high", "test", 3, "T3")));
        scene.block(1, 0, 0, false);
        scene.block(2, 0, 0, false);
        scene.block(3, 0, 0, false);
        scene.block(4, 0, 0, false);
        Map<BlockPos, String> keys = new HashMap<>();
        keys.put(new BlockPos(2, 0, 0), "high");
        keys.put(new BlockPos(3, 0, 0), "low");
        keys.put(new BlockPos(4, 0, 0), "middle");
        for (UpgradeDirection direction : UpgradeDirection.values()) {
            scene.eligible.clear();
            keys.forEach(
                (p, key) -> {
                    if (index.targets(key, direction)
                        .stream()
                        .anyMatch(DetectionResult::hasUsableTargets)) scene.eligible.add(p);
                });
            assertEquals(new BlockPos(direction == UpgradeDirection.UPGRADE ? 3 : 2, 0, 0), position(target(1)));
            assertEquals(new BlockPos(4, 0, 0), position(target(2)));
        }
    }

    @Test
    public void allSixDirectionsHandleNegativeCoordinatesAndNativeHitFaces() {
        for (BlockPos direction : new BlockPos(0, 0, 0).neighbors()) {
            Scene axis = new Scene();
            axis.block(direction.x, direction.y, direction.z, false);
            axis.block(direction.x * 3, direction.y * 3, direction.z * 3, true);
            MovingObjectPosition hit = PenetratingTarget
                .trace(start, vector(direction.x, direction.y, direction.z), 4.5, 1, axis);
            assertEquals(new BlockPos(direction.x * 3, direction.y * 3, direction.z * 3), position(hit));
        }
    }

    @Test
    public void diagonalTraversalCountsEachBlockOnceAndSkipsCornerOnlyVoxels() {
        scene.block(1, 1, 1, false);
        scene.block(2, 2, 2, true);
        scene.block(3, 3, 3, true);
        MovingObjectPosition hit = PenetratingTarget.trace(start, vector(1, 1, 1), 4.5, 2, scene);
        assertEquals(new BlockPos(3, 3, 3), position(hit));
        assertEquals(2, scene.eligibilityQueries);
        assertFalse(scene.inspected.contains(new BlockPos(1, 0, 0)));
    }

    @Test
    public void thinBlocksOnlyCountWhenTheirNativeSelectionShapeIsIntersected() {
        scene.block(1, 0, 0, false);
        Block thin = new Block(Material.iron) {};
        thin.setBlockBounds(0, 0, 0, 1, 0.4F, 1);
        scene.blocks.put(new BlockPos(2, 0, 0), thin);
        scene.eligible.add(new BlockPos(2, 0, 0));
        scene.block(3, 0, 0, true);
        assertEquals(new BlockPos(3, 0, 0), position(target(1)));
        MovingObjectPosition lowAim = PenetratingTarget.trace(vector(0.5, 0.2, 0.5), east, 4.5, 1, scene);
        assertEquals(new BlockPos(2, 0, 0), position(lowAim));
    }

    @Test
    public void unloadedSpaceStopsBeforeReadingItOrAnyBlockBehindIt() {
        scene.block(1, 0, 0, false);
        scene.unloaded.add(new BlockPos(2, 0, 0));
        scene.block(3, 0, 0, true);
        assertNull(target(1));
        assertFalse(scene.inspected.contains(new BlockPos(2, 0, 0)));
        assertFalse(scene.inspected.contains(new BlockPos(3, 0, 0)));
    }

    @Test
    public void penetrationRequiresAReachableSurfaceAndStopsAtTheSearchBoundary() {
        scene.block(6, 0, 0, false);
        scene.block(7, 0, 0, true);
        assertNull(target(1));
        scene.blocks.clear();
        scene.eligible.clear();
        scene.block(1, 0, 0, false);
        scene.block(33, 0, 0, true);
        assertEquals(new BlockPos(33, 0, 0), position(target(1)));
        scene.blocks.remove(new BlockPos(33, 0, 0));
        scene.block(34, 0, 0, true);
        assertNull(target(1));
        assertFalse(scene.inspected.contains(new BlockPos(34, 0, 0)));
    }

    @Test
    public void corruptParametersAndEmptyDirectionsDoNotReadTheWorld() {
        assertNull(target(-1));
        assertNull(target(ToolSettings.MAX_PENETRATION + 1));
        assertNull(PenetratingTarget.trace(start, vector(0, 0, 0), 4.5, 1, scene));
        assertNull(PenetratingTarget.trace(start, vector(Double.NaN, 0, 0), 4.5, 1, scene));
        assertNull(PenetratingTarget.trace(vector(Double.POSITIVE_INFINITY, 0, 0), east, 4.5, 1, scene));
        assertNull(PenetratingTarget.trace(start, east, -1, 1, scene));
        assertNull(PenetratingTarget.trace(start, east, Double.POSITIVE_INFINITY, 1, scene));
        assertTrue(scene.inspected.isEmpty());
    }

    private static final class Scene implements PenetratingTarget.Access {

        private final Map<BlockPos, Block> blocks = new HashMap<>();
        private final Set<BlockPos> eligible = new HashSet<>();
        private final Set<BlockPos> unloaded = new HashSet<>();
        private final Set<BlockPos> inspected = new HashSet<>();
        private int eligibilityQueries;

        void block(int x, int y, int z, boolean upgradeable) {
            BlockPos position = new BlockPos(x, y, z);
            blocks.put(position, new Block(Material.iron) {});
            if (upgradeable) eligible.add(position);
        }

        @Override
        public boolean loaded(BlockPos position) {
            return !unloaded.contains(position);
        }

        @Override
        public MovingObjectPosition hit(BlockPos position, Vec3 from, Vec3 to) {
            assertFalse(unloaded.contains(position));
            inspected.add(position);
            Block block = blocks.get(position);
            return block == null ? null : block.collisionRayTrace(null, position.x, position.y, position.z, from, to);
        }

        @Override
        public boolean eligible(BlockPos position) {
            eligibilityQueries++;
            return eligible.contains(position);
        }
    }
}
