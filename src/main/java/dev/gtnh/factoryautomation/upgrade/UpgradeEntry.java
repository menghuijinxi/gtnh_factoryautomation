package dev.gtnh.factoryautomation.upgrade;

import java.util.Objects;

/** A registered variant. The tier is an ordering value, never a block metadata or MTE ID. */
public final class UpgradeEntry {

    private final String key;
    private final String family;
    private final int tier;
    private final String grade;

    public UpgradeEntry(String key, String family, int tier, String grade) {
        this.key = Objects.requireNonNull(key);
        this.family = Objects.requireNonNull(family);
        this.tier = tier;
        this.grade = Objects.requireNonNull(grade);
    }

    public String getKey() {
        return key;
    }

    public String getFamily() {
        return family;
    }

    public int getTier() {
        return tier;
    }

    public String getGrade() {
        return grade;
    }

    boolean sameRegistration(UpgradeEntry other) {
        return family.equals(other.family) && tier == other.tier && grade.equals(other.grade);
    }
}
