package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.List;

import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** Integer transforms shared by capture, the client projection and the server placement plan. */
public final class BlueprintGeometry {

    public static final int MAX_CELLS = 262144;
    public static final int MAX_EDGE = 512;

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
        switch (Math.floorMod(turns, 4)) {
            case 1:
                return new BlockPos(-p.z, p.y, p.x);
            case 2:
                return new BlockPos(-p.x, p.y, -p.z);
            case 3:
                return new BlockPos(p.z, p.y, -p.x);
            default:
                return p;
        }
    }

    public static BlockPos place(BlockPos relative, BlockPos origin, int turns) {
        BlockPos p = rotate(relative, turns);
        return new BlockPos(origin.x + p.x, origin.y + p.y, origin.z + p.z);
    }

    /** Rotate block centers around the footprint center, with deterministic snapping to the block grid. */
    public static BlockPos rotate(BlockPos p, BlockPos centerTwice, int turns) {
        BlockPos rotated = rotate(p, turns);
        BlockPos rotatedCenter = rotate(centerTwice, turns);
        // Doubled coordinates preserve half-block centers. Mixed odd/even widths need a half-block grid snap;
        // calculate it from the saved coordinates every time, so four turns never accumulate rounding drift.
        return new BlockPos(
            rotated.x + Math.floorDiv(centerTwice.x - rotatedCenter.x, 2),
            rotated.y,
            rotated.z + Math.floorDiv(centerTwice.z - rotatedCenter.z, 2));
    }

    public static BlockPos place(BlockPos relative, BlockPos origin, int turns, BlockPos centerTwice) {
        BlockPos p = rotate(relative, centerTwice, turns);
        return new BlockPos(origin.x + p.x, origin.y + p.y, origin.z + p.z);
    }

    public static int facing(int side, int turns) {
        int[] sides = { 2, 5, 3, 4 };
        for (int i = 0; i < sides.length; i++) {
            if (sides[i] == side) return sides[Math.floorMod(i + turns, 4)];
        }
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
            (int) Math.floor(x + forwardX * (4 + depth) + forwardZ * lateral),
            (int) Math.floor(y) + vertical,
            (int) Math.floor(z + forwardZ * (4 + depth) - forwardX * lateral));
    }
}
