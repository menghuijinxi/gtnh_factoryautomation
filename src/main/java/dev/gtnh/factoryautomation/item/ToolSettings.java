package dev.gtnh.factoryautomation.item;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import dev.gtnh.factoryautomation.upgrade.ConnectedScan;
import dev.gtnh.factoryautomation.upgrade.EnergyUpgradeAxis;
import dev.gtnh.factoryautomation.upgrade.UpgradeDirection;

/** Per-tool settings. Absence of our tag preserves the defaults for tools from older versions. */
public final class ToolSettings {

    public static final int CONFIRM = 1;
    public static final int PREVIEW = 2;
    public static final int DOWNGRADE = 4;
    public static final int CONNECTED = 8;
    public static final int AMPERAGE = 16;
    public static final int CONNECTION = 32;
    public static final int DEFAULT = CONFIRM | PREVIEW | CONNECTED;
    public static final int MAX_PENETRATION = 32;
    private static final String TAG = "FactoryAutomationSettings";
    private static final String RADIUS_TAG = "FactoryAutomationChainRadius";
    private static final String PENETRATION_TAG = "FactoryAutomationPenetration";
    private final int flags;
    private final int chainRadius;
    private final int penetration;

    public ToolSettings(int flags) {
        this(flags, ConnectedScan.MIN_CHAIN_RADIUS);
    }

    public ToolSettings(int flags, int chainRadius) {
        this(flags, chainRadius, 0);
    }

    public ToolSettings(int flags, int chainRadius, int penetration) {
        int recognized = flags & (CONFIRM | PREVIEW | DOWNGRADE | CONNECTED | AMPERAGE | CONNECTION);
        this.flags = (recognized & CONNECTION) == 0 ? recognized : recognized & ~AMPERAGE;
        this.chainRadius = Math
            .max(ConnectedScan.MIN_CHAIN_RADIUS, Math.min(ConnectedScan.MAX_CHAIN_RADIUS, chainRadius));
        this.penetration = Math.max(0, Math.min(MAX_PENETRATION, penetration));
    }

    public static ToolSettings read(ItemStack stack) {
        NBTTagCompound nbt = stack == null ? null : stack.getTagCompound();
        return new ToolSettings(
            nbt != null && nbt.hasKey(TAG, 3) ? nbt.getInteger(TAG) : DEFAULT,
            nbt != null && nbt.hasKey(RADIUS_TAG, 3) ? nbt.getInteger(RADIUS_TAG) : ConnectedScan.MIN_CHAIN_RADIUS,
            nbt != null && nbt.hasKey(PENETRATION_TAG, 3) ? nbt.getInteger(PENETRATION_TAG) : 0);
    }

    public void write(ItemStack stack) {
        if (stack.getTagCompound() == null) stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound()
            .setInteger(TAG, flags);
        stack.getTagCompound()
            .setInteger(RADIUS_TAG, chainRadius);
        stack.getTagCompound()
            .setInteger(PENETRATION_TAG, penetration);
    }

    public int flags() {
        return flags;
    }

    public int chainRadius() {
        return chainRadius;
    }

    public ToolSettings withChainRadius(int radius) {
        return new ToolSettings(flags, radius, penetration);
    }

    public int penetration() {
        return penetration;
    }

    public ToolSettings withPenetration(int depth) {
        return new ToolSettings(flags, chainRadius, depth);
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

    public EnergyUpgradeAxis energyAxis() {
        if ((flags & CONNECTION) != 0) return EnergyUpgradeAxis.CONNECTION;
        return (flags & AMPERAGE) == 0 ? EnergyUpgradeAxis.VOLTAGE : EnergyUpgradeAxis.AMPERAGE;
    }

    public ToolSettings cycleEnergyAxis() {
        int cleared = flags & ~(AMPERAGE | CONNECTION);
        int next = energyAxis() == EnergyUpgradeAxis.VOLTAGE ? AMPERAGE
            : energyAxis() == EnergyUpgradeAxis.AMPERAGE ? CONNECTION : 0;
        return new ToolSettings(cleared | next, chainRadius, penetration);
    }

    public ToolSettings toggle(int option) {
        if (option != CONFIRM && option != PREVIEW && option != DOWNGRADE && option != AMPERAGE)
            throw new IllegalArgumentException();
        return new ToolSettings(flags ^ option, chainRadius, penetration);
    }

    public ToolSettings withConnected(boolean connected) {
        return new ToolSettings(connected ? flags | CONNECTED : flags & ~CONNECTED, chainRadius, penetration);
    }
}
