package dev.gtnh.factoryautomation.network;

import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** A reply is useful only for the latest request and the exact current target/settings. */
public final class PreviewQuery {

    private int serial;
    private PreviewRequest current;

    public PreviewRequest request(int dimension, BlockPos position, int flags, int slot) {
        current = new PreviewRequest(++serial, dimension, position, flags, slot);
        return current;
    }

    public boolean accepts(PreviewResponse response, int dimension, BlockPos position, int flags, int slot) {
        return current != null && response != null
            && response.id == current.id
            && response.dimension == current.dimension
            && dimension == current.dimension
            && current.position.equals(response.position)
            && current.position.equals(position)
            && response.flags == current.flags
            && flags == current.flags
            && response.slot == current.slot
            && slot == current.slot;
    }

    public void clear() {
        current = null;
    }
}
