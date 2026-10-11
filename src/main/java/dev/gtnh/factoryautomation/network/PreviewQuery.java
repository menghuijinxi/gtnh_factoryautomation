package dev.gtnh.factoryautomation.network;

import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** A reply is useful only for the latest request and the exact current target/settings. */
public final class PreviewQuery {

    private int serial;
    private PreviewRequest current;

    public PreviewRequest request(int dimension, BlockPos position, int flags, int slot) {
        return request(dimension, position, flags, slot, 1);
    }

    public PreviewRequest request(int dimension, BlockPos position, int flags, int slot, int chainRadius) {
        return request(dimension, position, flags, slot, chainRadius, 0);
    }

    public PreviewRequest request(int dimension, BlockPos position, int flags, int slot, int chainRadius,
        int penetration) {
        current = new PreviewRequest(++serial, dimension, position, flags, slot, chainRadius, penetration);
        return current;
    }

    public boolean accepts(PreviewResponse response, int dimension, BlockPos position, int flags, int slot) {
        return accepts(response, dimension, position, flags, slot, 1);
    }

    public boolean accepts(PreviewResponse response, int dimension, BlockPos position, int flags, int slot,
        int chainRadius) {
        return accepts(response, dimension, position, flags, slot, chainRadius, 0);
    }

    public boolean accepts(PreviewResponse response, int dimension, BlockPos position, int flags, int slot,
        int chainRadius, int penetration) {
        return current != null && response != null
            && response.id == current.id
            && response.dimension == current.dimension
            && dimension == current.dimension
            && current.position.equals(response.position)
            && current.position.equals(position)
            && response.flags == current.flags
            && flags == current.flags
            && response.chainRadius == current.chainRadius
            && chainRadius == current.chainRadius
            && response.penetration == current.penetration
            && penetration == current.penetration
            && response.slot == current.slot
            && slot == current.slot;
    }

    public void clear() {
        current = null;
    }
}
