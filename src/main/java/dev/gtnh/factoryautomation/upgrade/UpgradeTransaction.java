package dev.gtnh.factoryautomation.upgrade;

import java.util.List;

/** Coordinates validation, material escrow and rollback; game-specific work lives in the adapter. */
public final class UpgradeTransaction {

    public interface Operations {

        void validate(BlockPos position) throws UpgradeException;

        int take(int requested) throws UpgradeException;

        void refund(int count);

        void replace(BlockPos position) throws UpgradeException;

        boolean restore(BlockPos position);

        void approvePlacement(List<BlockPos> positions) throws UpgradeException;

        void recycle(int count);
    }

    private UpgradeTransaction() {}

    public static UpgradeFailure execute(List<BlockPos> positions, boolean creative, Operations operations) {
        if (positions.isEmpty()) return UpgradeFailure.CHANGED;
        // Validate the entire group before extracting anything or changing any block.
        try {
            for (BlockPos p : positions) operations.validate(p);
        } catch (UpgradeException | RuntimeException e) {
            return failure(e, UpgradeFailure.SPECIAL_STATE);
        }
        int taken = 0;
        if (!creative) {
            try {
                taken = operations.take(positions.size());
            } catch (UpgradeException | RuntimeException e) {
                return failure(e, UpgradeFailure.MATERIAL_ERROR);
            }
            if (taken != positions.size()) {
                operations.refund(taken);
                return UpgradeFailure.MATERIALS;
            }
        }
        int attempted = 0;
        try {
            for (BlockPos p : positions) {
                // Include the failing position: a replacement can throw after partially changing it.
                attempted++;
                operations.replace(p);
            }
            operations.approvePlacement(positions);
        } catch (UpgradeException | RuntimeException e) {
            int failedRestores = 0;
            for (int i = attempted - 1; i >= 0; i--) {
                try {
                    if (!operations.restore(positions.get(i))) failedRestores++;
                } catch (RuntimeException restoreError) {
                    failedRestores++;
                }
            }
            // Retain payment for positions that could not be restored, rather than duplicate new parts.
            if (!creative) operations.refund(Math.max(0, taken - failedRestores));
            return failedRestores == 0 ? failure(e, UpgradeFailure.PLACEMENT) : UpgradeFailure.ROLLBACK_FAILED;
        }
        if (!creative) operations.recycle(positions.size());
        return UpgradeFailure.SUCCESS;
    }

    private static UpgradeFailure failure(Exception error, UpgradeFailure fallback) {
        return error instanceof UpgradeException ? ((UpgradeException) error).failure : fallback;
    }
}
