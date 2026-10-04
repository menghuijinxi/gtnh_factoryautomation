package dev.gtnh.factoryautomation.upgrade;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** A coordinate without a World reference, also usable by the scan/transaction tests. */
public final class BlockPos {

    public final int x;
    public final int y;
    public final int z;

    public BlockPos(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public List<BlockPos> neighbors() {
        return Arrays.asList(
            new BlockPos(x + 1, y, z),
            new BlockPos(x - 1, y, z),
            new BlockPos(x, y + 1, z),
            new BlockPos(x, y - 1, z),
            new BlockPos(x, y, z + 1),
            new BlockPos(x, y, z - 1));
    }

    public boolean within(BlockPos origin, int radius) {
        return Math.abs((long) x - origin.x) <= radius && Math.abs((long) y - origin.y) <= radius
            && Math.abs((long) z - origin.z) <= radius;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof BlockPos)) return false;
        BlockPos p = (BlockPos) other;
        return x == p.x && y == p.y && z == p.z;
    }

    @Override
    public int hashCode() {
        return Objects.hash(x, y, z);
    }

    @Override
    public String toString() {
        return x + ", " + y + ", " + z;
    }
}
