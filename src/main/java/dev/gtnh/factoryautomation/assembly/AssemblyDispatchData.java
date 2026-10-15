package dev.gtnh.factoryautomation.assembly;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraftforge.common.DimensionManager;

/** One canonical custody store, retained even when a master/source chunk is unloaded or removed. */
public final class AssemblyDispatchData extends WorldSavedData {

    private static final String KEY = "factoryautomation_assembly_dispatch";
    public AssemblyLedger ledger = new AssemblyLedger();

    public AssemblyDispatchData(String name) {
        super(name);
    }

    public static AssemblyDispatchData get() {
        World world = DimensionManager.getWorld(0);
        if (world == null || world.isRemote) throw new IllegalStateException("No server overworld");
        AssemblyDispatchData data = (AssemblyDispatchData) world.mapStorage.loadData(AssemblyDispatchData.class, KEY);
        if (data == null) {
            data = new AssemblyDispatchData(KEY);
            world.mapStorage.setData(KEY, data);
            data.markDirty();
        }
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        ledger = AssemblyLedger.load(tag.getCompoundTag("ledger"));
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        tag.setTag("ledger", ledger.save());
    }
}
