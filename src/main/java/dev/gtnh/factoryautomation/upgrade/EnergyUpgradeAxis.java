package dev.gtnh.factoryautomation.upgrade;

public enum EnergyUpgradeAxis {

    VOLTAGE,
    AMPERAGE,
    CONNECTION;

    public String translationKey() {
        return "factoryautomation.energy_axis."
            + (this == VOLTAGE ? "voltage" : this == AMPERAGE ? "amperage" : "connection");
    }

    public String operationKey(UpgradeDirection direction) {
        return this == CONNECTION ? "factoryautomation.mode.switch" : direction.translationKey();
    }
}
