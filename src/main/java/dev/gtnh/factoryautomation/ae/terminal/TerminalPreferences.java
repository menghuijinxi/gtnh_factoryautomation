package dev.gtnh.factoryautomation.ae.terminal;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import appeng.api.config.Settings;
import appeng.api.config.SortDir;
import appeng.api.config.SortOrder;
import appeng.api.config.ViewItems;
import appeng.api.util.IConfigManager;
import appeng.util.ConfigManager;

/** Player-owned preferences survive logout and Forge's player cloning on respawn. */
public final class TerminalPreferences {

    private static final String LAST_MODE = "factoryautomation.lastTerminalMode";
    private static final String INVENTORY_VIEW = "factoryautomation.inventoryView";
    private static final String INVENTORY_SUBNET = "factoryautomation.inventorySubnet";

    private TerminalPreferences() {}

    public static TerminalMode lastMode(EntityPlayer player) {
        String saved = player.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getString(LAST_MODE);
        for (TerminalMode mode : TerminalMode.values()) if (mode.name()
            .equals(saved)) return mode;
        return TerminalMode.CRAFTING;
    }

    public static void remember(EntityPlayer player, TerminalMode mode) {
        if (player.worldObj.isRemote) return;
        persisted(player).setString(LAST_MODE, mode.name());
    }

    /** Empty selects the ordinary combined view; "local" and network ids select one network's direct stock. */
    public static String inventorySubnet(EntityPlayer player) {
        return player.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getString(INVENTORY_SUBNET);
    }

    public static void inventorySubnet(EntityPlayer player, String selection) {
        if (player.worldObj.isRemote) return;
        persisted(player).setString(INVENTORY_SUBNET, selection == null ? "" : selection);
    }

    /** Each open container gets its own settings, initialized from the player rather than the shared part. */
    public static IConfigManager inventoryView(EntityPlayer player) {
        ConfigManager config = new ConfigManager((manager, setting, value) -> {
            if (player.worldObj.isRemote) return;
            NBTTagCompound saved = new NBTTagCompound();
            manager.writeToNBT(saved);
            persisted(player).setTag(INVENTORY_VIEW, saved);
        });
        config.registerSetting(Settings.SORT_BY, SortOrder.NAME);
        config.registerSetting(Settings.VIEW_MODE, ViewItems.ALL);
        config.registerSetting(Settings.SORT_DIRECTION, SortDir.ASCENDING);
        config.readFromNBT(
            player.getEntityData()
                .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
                .getCompoundTag(INVENTORY_VIEW));
        return config;
    }

    private static NBTTagCompound persisted(EntityPlayer player) {
        NBTTagCompound root = player.getEntityData();
        if (!root.hasKey(EntityPlayer.PERSISTED_NBT_TAG, 10))
            root.setTag(EntityPlayer.PERSISTED_NBT_TAG, new NBTTagCompound());
        return root.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
    }
}
