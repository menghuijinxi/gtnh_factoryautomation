package dev.gtnh.factoryautomation.blueprint;

/** The editing action is independent of whole-machine or two-point capture. */
public enum BlueprintOperation {

    COPY,
    CUT,
    DELETE;

    public static BlueprintOperation from(int value) {
        return value >= 0 && value < values().length ? values()[value] : COPY;
    }

    public BlueprintOperation next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
