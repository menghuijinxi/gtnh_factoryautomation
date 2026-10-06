package dev.gtnh.factoryautomation.item;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import dev.gtnh.factoryautomation.upgrade.UpgradeDirection;

/** Per-tool settings. Absence of our tag preserves the defaults for tools from older versions. */
public final class ToolSettings {

    public static final int CONFIRM = 1;
    public static final int PREVIEW = 2;
    public static final int DOWNGRADE = 4;
    public static final int CONNECTED = 8;
    public static final int DEFAULT = CONFIRM | PREVIEW | CONNECTED;
    private static final String TAG = "FactoryAutomationSettings";
    private final int flags;

    public ToolSettings(int flags) {
        this.flags = flags & (CONFIRM | PREVIEW | DOWNGRADE | CONNECTED);
    }

    public static ToolSettings read(ItemStack stack) {
        NBTTagCompound nbt = stack == null ? null : stack.getTagCompound();
        return new ToolSettings(nbt != null && nbt.hasKey(TAG, 3) ? nbt.getInteger(TAG) : DEFAULT);
    }

    public void write(ItemStack stack) {
        if (stack.getTagCompound() == null) stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound()
            .setInteger(TAG, flags);
    }

    public int flags() {
        return flags;
    }

    public boolean confirm() {
        return (flags & CONFIRM) != 0;
    }

    public boolean preview() {
        return (flags & PREVIEW) != 0;
    }

    public boolean connected() {
        return (flags & CONNECTED) != 0;
    }

    public UpgradeDirection direction() {
        return (flags & DOWNGRADE) == 0 ? UpgradeDirection.UPGRADE : UpgradeDirection.DOWNGRADE;
    }

    public ToolSettings toggle(int option) {
        if (option != CONFIRM && option != PREVIEW && option != DOWNGRADE) throw new IllegalArgumentException();
        return new ToolSettings(flags ^ option);
    }

    public ToolSettings withConnected(boolean connected) {
        return new ToolSettings(connected ? flags | CONNECTED : flags & ~CONNECTED);
    }
}
