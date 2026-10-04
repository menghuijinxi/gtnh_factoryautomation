package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Complete six-face component scan. Never return a truncated component as an executable plan. */
public final class ConnectedScan {

    public interface Access {

        boolean loaded(BlockPos position);

        boolean matches(BlockPos position);
    }

    private ConnectedScan() {}

    public static List<BlockPos> scan(BlockPos origin, Access access, int limit, int radius) throws UpgradeException {
        if (limit < 1 || radius < 0) throw new IllegalArgumentException();
        List<BlockPos> result = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(origin);
        while (!queue.isEmpty()) {
            BlockPos p = queue.removeFirst();
            if (!visited.add(p)) continue;
            if (!access.loaded(p)) throw new UpgradeException(UpgradeFailure.UNLOADED);
            if (!access.matches(p)) continue;
            if (!p.within(origin, radius)) throw new UpgradeException(UpgradeFailure.TOO_FAR);
            if (result.size() == limit) throw new UpgradeException(UpgradeFailure.TOO_LARGE);
            result.add(p);
            queue.addAll(p.neighbors());
        }
        return result;
    }
}
