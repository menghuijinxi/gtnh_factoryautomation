package dev.gtnh.factoryautomation.upgrade;

import java.util.Collections;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.world.World;

/** Shared read-only selection for server execution and client outlines/counts. Never loads missing chunks. */
public final class WorldUpgradeSelection {

    private WorldUpgradeSelection() {}

    public static List<BlockPos> scan(World world, GregTechUpgradeDetector detector, BlockPos origin, String sourceKey,
        boolean connected, int chainRadius) throws UpgradeException {
        if (!connected) return Collections.singletonList(origin);
        Block sourceBlock = world.getBlock(origin.x, origin.y, origin.z);
        return ConnectedScan.scan(origin, new ConnectedScan.Access() {

            @Override
            public boolean loaded(BlockPos p) {
                // Outside world height/border is a known boundary, not an unloaded chunk.
                return !validPosition(p) || world.blockExists(p.x, p.y, p.z);
            }

            @Override
            public boolean matches(BlockPos p) {
                if (!validPosition(p) || world.getBlock(p.x, p.y, p.z) != sourceBlock) return false;
                DetectionResult result = detector.detect(world, p.x, p.y, p.z);
                return result.getSource() != null && sourceKey.equals(
                    result.getSource()
                        .getKey());
            }
        }, UpgradeService.MAX_BLOCKS, UpgradeService.MAX_RADIUS, chainRadius);
    }

    private static boolean validPosition(BlockPos p) {
        return p.y >= 0 && p.y < 256 && p.x >= -30000000 && p.x < 30000000 && p.z >= -30000000 && p.z < 30000000;
    }
}
