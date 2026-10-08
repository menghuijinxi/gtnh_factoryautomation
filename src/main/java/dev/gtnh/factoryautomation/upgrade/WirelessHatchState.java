package dev.gtnh.factoryautomation.upgrade;

import java.util.UUID;

/** Checks wireless account identity and computes capacity for the preserved, configurable amperage. */
final class WirelessHatchState {

    private WirelessHatchState() {}

    static void validateOwner(String savedOwner, UUID owner) throws UpgradeException {
        try {
            if (owner == null || !owner.equals(UUID.fromString(savedOwner))) {
                throw new IllegalArgumentException("Missing or inconsistent wireless owner");
            }
        } catch (IllegalArgumentException e) {
            throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
        }
    }

    static void validateAmperage(int amperes, int oldMaximum, int newMaximum) throws UpgradeException {
        if (oldMaximum <= 0 || oldMaximum != newMaximum || amperes <= 0 || amperes > oldMaximum) {
            throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
        }
    }

    static long capacity(long totalStorage, double overflowDivisor, int amperes) throws UpgradeException {
        if (totalStorage <= 0 || !Double.isFinite(overflowDivisor) || overflowDivisor < 1 || amperes <= 0) {
            throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
        }
        // Match MTEHatchWirelessMulti.maxEUStore, including the order of floating point operations.
        return (long) (totalStorage / (2 * overflowDivisor) * amperes);
    }

}
