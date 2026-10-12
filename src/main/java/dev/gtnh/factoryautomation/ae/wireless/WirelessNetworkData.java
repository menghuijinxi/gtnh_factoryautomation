package dev.gtnh.factoryautomation.ae.wireless;

import java.util.LinkedHashMap;
import java.util.Map;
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
            if (!directory.restore(
                new NetworkDirectory.Entry(
                    NetworkDirectory.parseId(entry.getString("id")),
                    NetworkDirectory.parseId(entry.getString("owner")),
                    entry.getInteger("number"),
                    entry.getString("name"))))
                continue;
            UUID id = NetworkDirectory.parseId(entry.getString("id"));
            NBTTagList points = entry.getTagList("points", 10);
            for (int p = 0; p < points.tagCount(); p++) {
                NBTTagCompound point = points.getCompoundTagAt(p);
                directory.track(
                    id,
                    new NetworkDirectory.Location(
                        point.getInteger("dimension"),
                        point.getInteger("x"),
                        point.getInteger("y"),
                        point.getInteger("z")));
            }
        }
        Map<UUID, UUID> redirects = new LinkedHashMap<>();
        NBTTagList migrations = tag.getTagList("migrations", 10);
        for (int i = 0; i < migrations.tagCount(); i++) {
            NBTTagCompound migration = migrations.getCompoundTagAt(i);
            redirects.put(
                NetworkDirectory.parseId(migration.getString("from")),
                NetworkDirectory.parseId(migration.getString("to")));
        }
        directory.restoreRedirects(redirects);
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
            NBTTagList points = new NBTTagList();
            for (NetworkDirectory.Location location : directory.locations(entry.id)) {
                NBTTagCompound point = new NBTTagCompound();
                point.setInteger("dimension", location.dimension);
                point.setInteger("x", location.x);
                point.setInteger("y", location.y);
                point.setInteger("z", location.z);
                points.appendTag(point);
            }
            saved.setTag("points", points);
            list.appendTag(saved);
        }
        tag.setTag("networks", list);
        NBTTagList migrations = new NBTTagList();
        directory.redirects()
            .forEach((from, to) -> {
                NBTTagCompound migration = new NBTTagCompound();
                migration.setString("from", from.toString());
                migration.setString("to", to.toString());
                migrations.appendTag(migration);
            });
        tag.setTag("migrations", migrations);
        tag.setInteger("version", 3);
    }
}
