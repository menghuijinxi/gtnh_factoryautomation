package dev.gtnh.factoryautomation.ae.wireless;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraftforge.common.DimensionManager;

public final class WirelessNetworkData extends WorldSavedData {

    private static final String KEY = "factoryautomation_wireless_networks";
    private NetworkDirectory directory = new NetworkDirectory();
    private UUID worldId = UUID.randomUUID();

    public WirelessNetworkData(String name) {
        super(name);
    }

    public static WirelessNetworkData get() {
        World world = DimensionManager.getWorld(0);
        if (world == null || world.isRemote) throw new IllegalStateException("No server overworld");
        WirelessNetworkData data = (WirelessNetworkData) world.mapStorage.loadData(WirelessNetworkData.class, KEY);
        if (data == null) {
            data = new WirelessNetworkData(KEY);
            world.mapStorage.setData(KEY, data);
            data.markDirty();
        }
        return data;
    }

    public NetworkDirectory directory() {
        return directory;
    }

    public UUID worldId() {
        return worldId;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        UUID saved = NetworkDirectory.parseId(tag.getString("world"));
        if (saved != null) worldId = saved;
        directory = new NetworkDirectory();
        NBTTagList list = tag.getTagList("networks", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            directory.restore(
                new NetworkDirectory.Entry(
                    NetworkDirectory.parseId(entry.getString("id")),
                    NetworkDirectory.parseId(entry.getString("owner")),
                    entry.getInteger("number"),
                    entry.getString("name")));
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        tag.setString("world", worldId.toString());
        NBTTagList list = new NBTTagList();
        for (NetworkDirectory.Entry entry : directory.entries()) {
            NBTTagCompound saved = new NBTTagCompound();
            saved.setString("id", entry.id.toString());
            saved.setString("owner", entry.owner.toString());
            saved.setInteger("number", entry.number);
            saved.setString("name", entry.name);
            list.appendTag(saved);
        }
        tag.setTag("networks", list);
        tag.setInteger("version", 1);
    }
}
