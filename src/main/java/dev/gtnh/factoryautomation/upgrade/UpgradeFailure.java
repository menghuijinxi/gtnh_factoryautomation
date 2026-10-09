package dev.gtnh.factoryautomation.upgrade;

/** Stable ordinal values for this version's container synchronization. */
public enum UpgradeFailure {

    READY,
    UNSUPPORTED,
    AMBIGUOUS,
    NO_HIGHER,
    UNKNOWN_FAMILY,
    UNLOADED,
    TIER_GAP,
    TOO_LARGE,
    TOO_FAR,
    PERMISSION,
    MACHINE_ADAPTER,
    INVENTORY,
    FLUID,
    BUSY,
    COVERS,
    SPECIAL_STATE,
    CHANGED,
    MATERIALS,
    MATERIAL_ERROR,
    PLACEMENT,
    ROLLBACK_FAILED,
    SUCCESS,
    NO_LOWER,
    ENERGY_CAPACITY,
    SCAN_LIMIT,
    NO_CONNECTION;

    public String translationKey() {
        return "factoryautomation.upgrade." + name().toLowerCase(java.util.Locale.ROOT);
    }

    public static UpgradeFailure byId(int id) {
        return id >= 0 && id < values().length ? values()[id] : UNSUPPORTED;
    }
}
