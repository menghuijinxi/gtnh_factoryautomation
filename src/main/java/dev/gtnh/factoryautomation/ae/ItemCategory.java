package dev.gtnh.factoryautomation.ae;

/** Stable bit positions are persisted on cards. Append new categories; never reorder these. */
public enum ItemCategory {

    SWORD,
    BOW,
    HELMET,
    CHESTPLATE,
    LEGGINGS,
    BOOTS,
    PICKAXE,
    AXE,
    SHOVEL,
    HOE,
    SHEARS,
    FISHING_ROD,
    OTHER_TOOL,
    FOOD,
    BLOCK,
    ORE,
    INGOT,
    NUGGET,
    DUST,
    GEM,
    PLATE,
    DUST_TINY,
    DUST_SMALL,
    DUST_NORMAL;

    public static final int ALL = (1 << values().length) - 1;
    public static final int ARMOR = HELMET.bit() | CHESTPLATE.bit() | LEGGINGS.bit() | BOOTS.bit();
    public static final int EQUIPMENT = SWORD.bit() | BOW.bit() | ARMOR;

    public int bit() {
        return 1 << ordinal();
    }

    public String translationKey() {
        return "factoryautomation.category." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
