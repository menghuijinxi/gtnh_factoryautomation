package dev.gtnh.factoryautomation.monitor;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraftforge.common.DimensionManager;

/** First-version checkpoint shares Minecraft's save lifecycle; no live-world access from background threads. */
public final class MonitorData extends WorldSavedData {

    private static final String KEY = "factoryautomation_monitor";
    public UUID saveId = UUID.randomUUID();
    public MachineDirectory directory = new MachineDirectory();
    public ProductionLedger ledger = new ProductionLedger();
    private boolean valid;
    private boolean writable = true;

    public MonitorData(String name) {
        super(name);
    }

    public static MonitorData get() {
        World world = DimensionManager.getWorld(0);
        if (world == null || world.isRemote) return null;
        MonitorData data = (MonitorData) world.mapStorage.loadData(MonitorData.class, KEY);
        java.io.File file = world.getSaveHandler()
            .getMapFileFromName(KEY);
        if ((data == null || !data.valid) && file != null && file.exists())
            throw new IllegalStateException("Monitor checkpoint could not be loaded; preserving " + file);
        if (data == null) {
            data = new MonitorData(KEY);
            data.valid = true;
            world.mapStorage.setData(KEY, data);
            data.markDirty();
        }
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        valid = false;
        writable = false;
        if (tag.getInteger("version") != 1) throw new IllegalArgumentException("Unsupported monitor save format");
        saveId = UUID.fromString(tag.getString("saveId"));
        directory = MachineDirectory.load(tag.getTagList("machines", 10));
        ledger = ProductionLedger.load(tag.getCompoundTag("production"));
        valid = true;
        writable = true;
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        if (!writable) throw new IllegalStateException("Preserving invalid monitor checkpoint");
        tag.setInteger("version", 1);
        tag.setString("saveId", saveId.toString());
        tag.setTag("machines", directory.save());
        tag.setTag("production", ledger.save());
    }
}
