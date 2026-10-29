package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.List;

import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** Integer transforms shared by capture, the client projection and the server placement plan. */
public final class BlueprintGeometry {

    public static final int MAX_CELLS = 262144;
    public static final int MAX_EDGE = 512;
    public static final int PREVIEW_DISTANCE = 4;
    private static final BlockPos[] DIRECTIONS = { new BlockPos(0, -1, 0), new BlockPos(0, 1, 0),
        new BlockPos(0, 0, -1), new BlockPos(0, 0, 1), new BlockPos(-1, 0, 0), new BlockPos(1, 0, 0) };

    private BlueprintGeometry() {}

    public static List<BlockPos> region(BlockPos first, BlockPos second) {
        long dx = Math.abs((long) first.x - second.x) + 1;
        long dy = Math.abs((long) first.y - second.y) + 1;
        long dz = Math.abs((long) first.z - second.z) + 1;
        if (dx > MAX_EDGE || dy > MAX_EDGE || dz > MAX_EDGE || dx * dy * dz > MAX_CELLS)
            throw new IllegalArgumentException("factoryautomation.blueprint.too_large");
        List<BlockPos> positions = new ArrayList<>((int) (dx * dy * dz));
        for (int iy = 0; iy < dy; iy++) {
            for (int iz = 0; iz < dz; iz++) {
                for (int ix = 0; ix < dx; ix++) positions.add(
                    new BlockPos(
                        Math.min(first.x, second.x) + ix,
                        Math.min(first.y, second.y) + iy,
                        Math.min(first.z, second.z) + iz));
            }
        }
        return positions;
    }

    public static BlockPos rotate(BlockPos p, int turns) {
        return BlueprintRotation.rotate(p, turns);
    }

    public static BlockPos place(BlockPos relative, BlockPos origin, int turns) {
        BlockPos p = rotate(relative, turns);
        return new BlockPos(origin.x + p.x, origin.y + p.y, origin.z + p.z);
    }

    /** Rotate block centers around the saved center, with deterministic snapping to the block grid. */
    public static BlockPos rotate(BlockPos p, BlockPos centerTwice, int turns) {
        BlockPos rotated = rotate(p, turns);
        BlockPos rotatedCenter = rotate(centerTwice, turns);
        // Doubled coordinates preserve half-block centers. Mixed odd/even widths need a half-block grid snap;
        // calculate it from the saved coordinates every time, so four turns never accumulate rounding drift.
        return new BlockPos(
            rotated.x + Math.floorDiv(centerTwice.x - rotatedCenter.x, 2),
            rotated.y + Math.floorDiv(centerTwice.y - rotatedCenter.y, 2),
            rotated.z + Math.floorDiv(centerTwice.z - rotatedCenter.z, 2));
    }

    public static BlockPos place(BlockPos relative, BlockPos origin, int turns, BlockPos centerTwice) {
        BlockPos p = rotate(relative, centerTwice, turns);
        return new BlockPos(origin.x + p.x, origin.y + p.y, origin.z + p.z);
    }

    public static int facing(int side, int turns) {
        if (side < 0 || side >= DIRECTIONS.length) return side;
        BlockPos rotated = rotate(DIRECTIONS[side], turns);
        for (int i = 0; i < DIRECTIONS.length; i++) if (rotated.equals(DIRECTIONS[i])) return i;
        return side;
    }

    /** Face the player across the projection anchor, snapping horizontal yaw to the nearest cardinal direction. */
    public static int facingPlayer(float yaw) {
        int[] sides = { 2, 5, 3, 4 };
        return sides[Math.floorMod((int) Math.floor(yaw / 90.0 + 0.5), 4)];
    }

    public static int rotationTowardPlayer(int savedFacing, float yaw, int manualTurns) {
        int target = facingPlayer(yaw);
        for (int turns = 0; turns < 4; turns++)
            if (facing(savedFacing, turns) == target) return Math.floorMod(turns + manualTurns, 4);
        // Horizontal rotation cannot redirect a controller whose saved front is vertical.
        return Math.floorMod(manualTurns, 4);
    }

    public static BlockPos inFront(double x, double y, double z, float yaw, int lateral, int vertical, int depth) {
        double angle = Math.toRadians(yaw);
        double forwardX = -Math.sin(angle);
        double forwardZ = Math.cos(angle);
        return new BlockPos(
            (int) Math.floor(x + forwardX * (PREVIEW_DISTANCE + depth) + forwardZ * lateral),
            (int) Math.floor(y) + vertical,
            (int) Math.floor(z + forwardZ * (PREVIEW_DISTANCE + depth) - forwardX * lateral));
    }

    /** Center the rotated footprint ahead of the player, keeping its nearest edge beyond the requested gap. */
    public static BlockPos inFront(double x, int bottomY, double z, float yaw, BlockPos min, BlockPos max, int lateral,
        int vertical, int depth) {
        double angle = Math.toRadians(yaw);
        double forwardX = -Math.sin(angle), forwardZ = Math.cos(angle);
        double centerX = (min.x + max.x + 1) / 2.0, centerZ = (min.z + max.z + 1) / 2.0;
        double radius = Math.abs(forwardX) * (max.x - min.x + 1) / 2.0 + Math.abs(forwardZ) * (max.z - min.z + 1) / 2.0;
        double gap = PREVIEW_DISTANCE + depth;
        int originX = (int) Math.floor(x + forwardX * (gap + radius) + forwardZ * lateral - centerX + 0.5);
        int originZ = (int) Math.floor(z + forwardZ * (gap + radius) - forwardX * lateral - centerZ + 0.5);
        double nearest = forwardX * (originX + centerX - x) + forwardZ * (originZ + centerZ - z) - radius;
        // Snapping to the block grid may pull an edge closer. Move outward along the dominant axis so even
        // diagonal views and wide machines keep the gap; manual negative depth still permits moving closer.
        double shortfall = gap - nearest;
        if (shortfall > 1.0e-7) {
            if (Math.abs(forwardX) > Math.abs(forwardZ))
                originX += (forwardX > 0 ? 1 : -1) * (int) Math.ceil(shortfall / Math.abs(forwardX) - 1.0e-7);
            else originZ += (forwardZ > 0 ? 1 : -1) * (int) Math.ceil(shortfall / Math.abs(forwardZ) - 1.0e-7);
        }
        return new BlockPos(originX, bottomY - min.y + vertical, originZ);
    }
}
