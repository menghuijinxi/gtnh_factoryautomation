package dev.gtnh.factoryautomation.upgrade;

import net.minecraft.nbt.NBTTagCompound;

/** Canonical amperage migration for the reviewed laser/wireless receivers; default operation follows the new rating. */
final class EnergyHatchState {

    private EnergyHatchState() {}

    static int targetAmperes(int configured, int oldMaximum, int newMaximum) throws UpgradeException {
        if (oldMaximum <= 0 || newMaximum <= 0 || configured <= 0 || configured > oldMaximum)
            throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
        return configured == oldMaximum ? newMaximum : Math.min(configured, newMaximum);
    }

    static void writeAmperes(NBTTagCompound state, int amperes, int maximum, boolean configurable) {
        if (configurable && amperes != maximum) state.setInteger("amperes", amperes);
        else state.removeTag("amperes");
    }

    static long wiredCapacity(long voltage, int amperes) throws UpgradeException {
        try {
            return Math.addExact(512L, Math.multiplyExact(Math.multiplyExact(voltage, 4L), amperes));
        } catch (ArithmeticException e) {
            throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
        }
    }

    static long laserCapacity(long voltage, int amperes) throws UpgradeException {
        try {
            return Math.multiplyExact(Math.multiplyExact(voltage, 24L), amperes);
        } catch (ArithmeticException e) {
            throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
        }
    }
}
