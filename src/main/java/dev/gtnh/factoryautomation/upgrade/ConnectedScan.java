package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Complete component scan using a bounded distance for each link. Never returns a truncated plan. */
public final class ConnectedScan {

    public static final int MIN_CHAIN_RADIUS = 1;
    public static final int MAX_CHAIN_RADIUS = 8;
    public static final int MAX_SCAN_POSITIONS = 262144;

    public interface Access {

        boolean loaded(BlockPos position);

        boolean matches(BlockPos position);
    }

    private ConnectedScan() {}

    public static List<BlockPos> scan(BlockPos origin, Access access, int limit, int radius) throws UpgradeException {
        return scan(origin, access, limit, radius, MIN_CHAIN_RADIUS);
    }

    public static List<BlockPos> scan(BlockPos origin, Access access, int limit, int radius, int chainRadius)
        throws UpgradeException {
        if (limit < 1 || radius < 0 || chainRadius < MIN_CHAIN_RADIUS || chainRadius > MAX_CHAIN_RADIUS)
            throw new IllegalArgumentException();
        List<BlockPos> offsets = offsets(chainRadius);
        List<BlockPos> result = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        inspect(origin, origin, access, limit, radius, visited, result, queue);
        while (!queue.isEmpty()) {
            BlockPos p = queue.removeFirst();
            for (BlockPos offset : offsets) {
                inspect(
                    new BlockPos(p.x + offset.x, p.y + offset.y, p.z + offset.z),
                    origin,
                    access,
                    limit,
                    radius,
                    visited,
                    result,
                    queue);
            }
        }
        return result;
    }

    private static void inspect(BlockPos p, BlockPos origin, Access access, int limit, int radius,
        Set<BlockPos> visited, List<BlockPos> result, ArrayDeque<BlockPos> queue) throws UpgradeException {
        if (visited.contains(p)) return;
        if (visited.size() == MAX_SCAN_POSITIONS) throw new UpgradeException(UpgradeFailure.SCAN_LIMIT);
        visited.add(p);
        if (!access.loaded(p)) throw new UpgradeException(UpgradeFailure.UNLOADED);
        if (!access.matches(p)) return;
        if (!p.within(origin, radius)) throw new UpgradeException(UpgradeFailure.TOO_FAR);
        if (result.size() == limit) throw new UpgradeException(UpgradeFailure.TOO_LARGE);
        result.add(p);
        queue.addLast(p);
    }

    private static List<BlockPos> offsets(int radius) {
        if (radius == MIN_CHAIN_RADIUS) return new BlockPos(0, 0, 0).neighbors();
        List<BlockPos> offsets = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    int distanceSquared = x * x + y * y + z * z;
                    if (distanceSquared > 0 && distanceSquared <= radius * radius) offsets.add(new BlockPos(x, y, z));
                }
            }
        }
        return offsets;
    }
}
