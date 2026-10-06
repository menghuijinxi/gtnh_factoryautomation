package dev.gtnh.factoryautomation.upgrade;

import java.util.Collections;
import java.util.List;

import net.minecraft.world.World;

/** Shared read-only selection for server execution and client outlines/counts. Never loads missing chunks. */
public final class WorldUpgradeSelection {

    private WorldUpgradeSelection() {}

    public static List<BlockPos> scan(World world, GregTechUpgradeDetector detector, BlockPos origin, String sourceKey,
        boolean connected) throws UpgradeException {
        if (!connected) return Collections.singletonList(origin);
        return ConnectedScan.scan(origin, new ConnectedScan.Access() {

            @Override
            public boolean loaded(BlockPos p) {
                // Outside world height/border is a known boundary, not an unloaded chunk.
                return !validPosition(p) || world.blockExists(p.x, p.y, p.z);
            }

            @Override
            public boolean matches(BlockPos p) {
                if (!validPosition(p)) return false;
                DetectionResult result = detector.detect(world, p.x, p.y, p.z);
                return result.getSource() != null && sourceKey.equals(
                    result.getSource()
                        .getKey());
            }
        }, UpgradeService.MAX_BLOCKS, UpgradeService.MAX_RADIUS);
    }

    private static boolean validPosition(BlockPos p) {
        return p.y >= 0 && p.y < 256 && p.x >= -30000000 && p.x < 30000000 && p.z >= -30000000 && p.z < 30000000;
    }
}
