package dev.gtnh.factoryautomation.ae.terminal;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

/** Player-owned preferences survive logout and Forge's player cloning on respawn. */
public final class TerminalPreferences {

    private static final String LAST_MODE = "factoryautomation.lastTerminalMode";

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
        NBTTagCompound root = player.getEntityData();
        if (!root.hasKey(EntityPlayer.PERSISTED_NBT_TAG, 10))
            root.setTag(EntityPlayer.PERSISTED_NBT_TAG, new NBTTagCompound());
        root.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .setString(LAST_MODE, mode.name());
    }
}
