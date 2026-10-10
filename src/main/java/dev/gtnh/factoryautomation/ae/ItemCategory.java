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
    DUST_NORMAL, // Reserved legacy alias; normal dust now uses DUST. Never reuse this persisted bit.
    CRUSHED,
    CRUSHED_PURIFIED,
    CRUSHED_CENTRIFUGED,
    DUST_PURE,
    DUST_IMPURE,
    GEM_CRUSHED,
    GEM_CRUSHED_PURIFIED;

    public static final java.util.List<ItemCategory> SELECTABLE = java.util.Collections.unmodifiableList(
        java.util.Arrays.stream(values())
            .filter(ItemCategory::isSelectable)
            .collect(java.util.stream.Collectors.toList()));
    public static final int ALL = ((1 << values().length) - 1) & ~DUST_NORMAL.bit();
    public static final int ARMOR = HELMET.bit() | CHESTPLATE.bit() | LEGGINGS.bit() | BOOTS.bit();
    public static final int EQUIPMENT = SWORD.bit() | BOW.bit() | ARMOR;

    public int bit() {
        return 1 << ordinal();
    }

    public boolean isSelectable() {
        return this != DUST_NORMAL;
    }

    public String translationKey() {
        return "factoryautomation.category." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
