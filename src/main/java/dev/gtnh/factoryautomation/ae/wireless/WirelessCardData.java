package dev.gtnh.factoryautomation.ae.wireless;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

/** Binding identity and display fields understood by the native AE memory card tooltip. */
public final class WirelessCardData {

    public static final String SETTINGS = "factoryautomation.wireless.memory";
    private static final String TOOLTIP = "factoryautomation.wireless.select_network";

    private WirelessCardData() {}

    public static NBTTagCompound save(UUID world, NetworkDirectory.Entry entry) {
        return save(world, entry, TOOLTIP);
    }

    public static NBTTagCompound save(UUID world, NetworkDirectory.Entry entry, String tooltip) {
        NBTTagCompound saved = new NBTTagCompound();
        saved.setString("network", entry.id.toString());
        saved.setString("world", world.toString());
        refresh(saved, world, entry, tooltip);
        return saved;
    }

    /** Refresh legacy cards and renamed networks without changing their binding or another world's settings. */
    public static boolean refresh(NBTTagCompound saved, UUID world, NetworkDirectory.Entry entry) {
        return refresh(saved, world, entry, TOOLTIP);
    }

    public static boolean refresh(NBTTagCompound saved, UUID world, NetworkDirectory.Entry entry, String tooltip) {
        if (entry == null || !entry.id.equals(NetworkDirectory.parseId(saved.getString("network")))
            || !world.equals(NetworkDirectory.parseId(saved.getString("world")))) return false;
        String name = NetworkDirectory.cleanName(entry.name);
        String label = "#" + entry.number + (name.isEmpty() ? "" : "  " + name);
        if (saved.getInteger("number") == entry.number && saved.getString("name")
            .equals(name)
            && saved.getString("tooltip")
                .equals(tooltip)
            && saved.getString("custom_name")
                .equals(label))
            return false;
        saved.setInteger("number", entry.number);
        saved.setString("name", name);
        // ToolMemoryCard localizes tooltip and displays custom_name verbatim on the next line.
        saved.setString("tooltip", tooltip);
        saved.setString("custom_name", label);
        return true;
    }
}
