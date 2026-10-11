package dev.gtnh.factoryautomation.upgrade;

import net.minecraft.nbt.NBTTagCompound;

/** Copies reviewed persistent settings onto the new model's defaults, never its identity or runtime state. */
final class MachineStateMigration {

    enum Profile {
        BASE,
        BASIC,
        HATCH,
        WIRELESS_MULTI,
        ENERGY_MULTI,
        LASER,
        MUFFLER
    }

    private static final String[] BASE_SETTINGS = { "mFacing", "mOwnerName", "mOwnerUuid", "mLockUpgrade", "mColor",
        "mMuffler", "mWorks", "mInputDisabled", "mOutputDisabled", "mStoredEnergy" };
    private static final String[] BASIC_SETTINGS = { "mMainFacing", "mFluidTransfer", "mItemTransfer",
        "mAllowInputFromOutputSide", "mDisableFilter", "mDisableMultiStack" };
    private static final String[] HATCH_SETTINGS = { "texturePage", "textureIndex" };
    private static final String[] WIRELESS_SETTINGS = { "amperes" };
    private static final String[] MUFFLER_SETTINGS = { "Inventory", "mActive" };

    private MachineStateMigration() {}

    static NBTTagCompound migrate(NBTTagCompound original, NBTTagCompound defaults, Profile profile, long capacity)
        throws UpgradeException {
        NBTTagCompound migrated = (NBTTagCompound) defaults.copy();
        copy(original, migrated, BASE_SETTINGS);
        if (profile == Profile.BASIC) copy(original, migrated, BASIC_SETTINGS);
        if (hatchSettings(profile)) copy(original, migrated, HATCH_SETTINGS);
        if (configuredAmperes(profile)) copy(original, migrated, WIRELESS_SETTINGS);
        if (profile == Profile.MUFFLER) copy(original, migrated, MUFFLER_SETTINGS);
        migrated.setLong("mStoredEnergy", retainedEnergy(original.getLong("mStoredEnergy"), capacity, profile));
        return migrated;
    }

    static long retainedEnergy(long energy, long capacity, Profile profile) throws UpgradeException {
        // Mufflers do not store EU. Keep the existing positive-capacity requirement for powered machines.
        if (profile == Profile.MUFFLER && capacity == 0 && energy == 0) return 0;
        return retainedEnergy(energy, capacity);
    }

    static long retainedEnergy(long energy, long capacity) throws UpgradeException {
        if (energy < 0 || capacity <= 0) throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
        return Math.min(energy, capacity);
    }

    static void verify(NBTTagCompound original, NBTTagCompound actual, Profile profile) throws UpgradeException {
        verify(original, actual, BASE_SETTINGS);
        if (profile == Profile.BASIC) verify(original, actual, BASIC_SETTINGS);
        if (hatchSettings(profile)) verify(original, actual, HATCH_SETTINGS);
        if (configuredAmperes(profile)) verify(original, actual, WIRELESS_SETTINGS);
        if (profile == Profile.MUFFLER) verify(original, actual, MUFFLER_SETTINGS);
    }

    private static boolean hatchSettings(Profile profile) {
        return profile == Profile.HATCH || profile == Profile.WIRELESS_MULTI
            || profile == Profile.ENERGY_MULTI
            || profile == Profile.LASER
            || profile == Profile.MUFFLER;
    }

    static boolean configuredAmperes(Profile profile) {
        return profile == Profile.WIRELESS_MULTI || profile == Profile.LASER;
    }

    private static void copy(NBTTagCompound source, NBTTagCompound target, String[] keys) {
        for (String key : keys) {
            if (source.hasKey(key)) target.setTag(
                key,
                source.getTag(key)
                    .copy());
        }
    }

    private static void verify(NBTTagCompound source, NBTTagCompound actual, String[] keys) throws UpgradeException {
        for (String key : keys) {
            if (source.hasKey(key) && !source.getTag(key)
                .equals(actual.getTag(key))) {
                throw new UpgradeException(UpgradeFailure.PLACEMENT);
            }
        }
    }
}
