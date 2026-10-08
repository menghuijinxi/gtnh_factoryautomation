package dev.gtnh.factoryautomation.upgrade;

public enum EnergyUpgradeAxis {

    VOLTAGE,
    AMPERAGE;

    public String translationKey() {
        return "factoryautomation.energy_axis." + (this == VOLTAGE ? "voltage" : "amperage");
    }
}
