package dev.gtnh.factoryautomation.upgrade;

import java.util.Optional;

/** Reviewed wireless receivers share voltage progression only when their rated amperage agrees. */
final class WirelessHatchFamily {

    static final String GT_MULTI = "tectech.thing.metaTileEntity.hatch.MTEHatchWirelessMulti";
    static final String GT_ENERGY_MULTI = "tectech.thing.metaTileEntity.hatch.MTEHatchEnergyMulti";
    static final String NHU_MULTI = "com.xir.NHUtilities.common.machine.hatch.MTEWirelessHatchEnergyMulti";

    private WirelessHatchFamily() {}

    static boolean supportsMulti(String className, String superclassName) {
        // NH Utilities 1.7.0 changes textures/descriptions and construction, but inherits GT's
        // persistent state, capacity and wireless account handling. Other subclasses need review.
        return GT_MULTI.equals(className) && GT_ENERGY_MULTI.equals(superclassName)
            || NHU_MULTI.equals(className) && GT_MULTI.equals(superclassName);
    }

    static Optional<String> identify(String className, String superclassName, int tier, int ratedAmperes) {
        if (!supportsMulti(className, superclassName) || tier < 0 || ratedAmperes <= 0) return Optional.empty();
        // Use the registered fields, not a translated name, ID offset or the adjustable amperes setting.
        // This also connects NHU UMV/MAX with GT's UXV wireless lasers of the same amperage.
        return Optional.of("machine|wireless-energy-multi|amperes:" + ratedAmperes);
    }
}
