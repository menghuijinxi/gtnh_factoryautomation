package dev.gtnh.factoryautomation.upgrade;

public enum UpgradeDirection {

    UPGRADE,
    DOWNGRADE;

    public String translationKey() {
        return "factoryautomation.mode." + name().toLowerCase(java.util.Locale.ROOT);
    }

    public String completedKey() {
        return this == UPGRADE ? "factoryautomation.upgrade.completed" : "factoryautomation.downgrade.completed";
    }
}
