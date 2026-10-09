package dev.gtnh.factoryautomation.upgrade;

import java.util.Optional;

/** Reviewed input hatches can change one rating while retaining their connection type and the other rating. */
final class EnergyHatchFamily {

    static final String PREFIX = "energy-receiver|";
    static final String STANDARD = "gregtech.api.metatileentity.implementations.MTEHatchEnergy";
    static final String WIRELESS = "gregtech.api.metatileentity.implementations.MTEWirelessEnergy";
    static final String MULTI = WirelessHatchFamily.GT_ENERGY_MULTI;
    static final String LASER = "tectech.thing.metaTileEntity.hatch.MTEHatchEnergyTunnel";
    private static final String HATCH = "gregtech.api.metatileentity.implementations.MTEHatch";

    enum Kind {
        WIRED,
        WIRELESS,
        LASER
    }

    private EnergyHatchFamily() {}

    static boolean oppositeConnection(Kind source, Kind target) {
        return source != null && target != null && ((source == Kind.WIRELESS) != (target == Kind.WIRELESS));
    }

    static boolean canMigrate(Kind source, Kind target) {
        return source != null && target != null && (source == target || oppositeConnection(source, target));
    }

    static Optional<Kind> kind(String className, String superclassName) {
        if (STANDARD.equals(className) && HATCH.equals(superclassName)
            || MULTI.equals(className) && HATCH.equals(superclassName)) return Optional.of(Kind.WIRED);
        if (WIRELESS.equals(className) && STANDARD.equals(superclassName)
            || WirelessHatchFamily.supportsMulti(className, superclassName)) return Optional.of(Kind.WIRELESS);
        if (LASER.equals(className) && MULTI.equals(superclassName)) return Optional.of(Kind.LASER);
        return Optional.empty();
    }

    static UpgradeEntry entry(String key, Kind kind, int voltageTier, int ratedAmperes, EnergyUpgradeAxis axis,
        String voltageName) {
        if (kind == null || voltageTier < 0
            || ratedAmperes <= 0
            || axis == null
            || axis == EnergyUpgradeAxis.CONNECTION) throw new IllegalArgumentException("Invalid rating or axis");
        String family = PREFIX + kind
            + (axis == EnergyUpgradeAxis.VOLTAGE ? "|amperes:" + ratedAmperes : "|voltage:" + voltageTier);
        return new UpgradeEntry(
            key,
            family,
            axis == EnergyUpgradeAxis.VOLTAGE ? voltageTier : ratedAmperes,
            voltageName + " / " + ratedAmperes + " A");
    }
}
