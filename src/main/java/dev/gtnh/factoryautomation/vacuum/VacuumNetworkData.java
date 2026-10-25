package dev.gtnh.factoryautomation.vacuum;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;

import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.ae.wireless.WirelessNetworkData;

/** Reuse identity and NBT rules, with a separate world directory from numbered AE networks. */
public final class VacuumNetworkData extends WirelessNetworkData {

    private static final String KEY = "factoryautomation_vacuum_channels";
    private final Map<UUID, Integer> colors = new HashMap<>();

    public VacuumNetworkData(String name) {
        super(name);
    }

    /** Keep color groups after all their ports unload, without changing the channel's transport identity. */
    public void registerColor(UUID id, int color) {
        if (directory().get(id) == null || color < -1 || color > 15) return;
        int mask = colors.getOrDefault(id, 0) | 1 << (color + 1);
        if (colors.getOrDefault(id, 0) == mask) return;
        colors.put(id, mask);
        markDirty();
    }

    public boolean visible(UUID id, int color) {
        return directory().get(id) != null && color >= -1
            && color <= 15
            && (colors.getOrDefault(id, 1) & 1 << (color + 1)) != 0;
    }

    public List<NetworkDirectory.Entry> visibleEntries(int color) {
        List<NetworkDirectory.Entry> entries = new ArrayList<>();
        for (NetworkDirectory.Entry entry : directory().entries()) {
            if (visible(entry.id, color)) entries.add(entry);
        }
        return entries;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        colors.clear();
        NBTTagList saved = tag.getTagList("channelColors", 10);
        for (int i = 0; i < saved.tagCount(); i++) {
            NBTTagCompound entry = saved.getCompoundTagAt(i);
            UUID id = NetworkDirectory.parseId(entry.getString("id"));
            int mask = entry.getInteger("colors") & 0x1FFFF;
            if (directory().get(id) != null && mask != 0) colors.put(id, mask);
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        NBTTagList saved = new NBTTagList();
        for (NetworkDirectory.Entry channel : directory().entries()) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setString("id", channel.id.toString());
            entry.setInteger("colors", colors.getOrDefault(channel.id, 1));
            saved.appendTag(entry);
        }
        tag.setTag("channelColors", saved);
    }

    public static VacuumNetworkData get() {
        World world = DimensionManager.getWorld(0);
        if (world == null || world.isRemote) throw new IllegalStateException("No server overworld");
        VacuumNetworkData data = (VacuumNetworkData) world.mapStorage.loadData(VacuumNetworkData.class, KEY);
        if (data == null) {
            data = new VacuumNetworkData(KEY);
            world.mapStorage.setData(KEY, data);
            data.markDirty();
        }
        return data;
    }
}
