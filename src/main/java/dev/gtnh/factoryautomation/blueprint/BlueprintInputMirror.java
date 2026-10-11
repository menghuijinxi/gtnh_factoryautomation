package dev.gtnh.factoryautomation.blueprint;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Optional adapter for the binding contract in ProgrammableHatches 0.2.0p25. */
final class BlueprintInputMirror {

    private static final String TYPE = "reobf.proghatches.gt.metatileentity.DualInputHatchSlave";
    private static final String REFERENCE = "inputMirrorMaster";

    private BlueprintInputMirror() {}

    static boolean matches(NBTTagCompound settings) {
        return "gt".equals(settings.getString("adapter")) && TYPE.equals(
            settings.getCompoundTag("copied")
                .getString("type"));
    }

    static void captureReferences(List<BlueprintData.Cell> cells, BlockPos origin) {
        Set<BlockPos> included = new HashSet<>();
        for (BlueprintData.Cell cell : cells)
            if (!cell.air() && "gt".equals(cell.settings.getString("adapter"))) included.add(cell.relative);
        for (BlueprintData.Cell cell : cells) {
            if (!matches(cell.settings)) continue;
            NBTTagCompound copied = cell.settings.getCompoundTag("copied");
            if (!copied.getBoolean("masterSet")) continue;
            BlockPos master = master(copied);
            BlockPos relative = new BlockPos(master.x - origin.x, master.y - origin.y, master.z - origin.z);
            if (included.contains(relative))
                cell.settings.setIntArray(REFERENCE, new int[] { relative.x, relative.y, relative.z });
        }
    }

    static void relocate(NBTTagCompound settings, BlueprintData data, BlockPos origin, int turns) {
        if (!matches(settings) || !settings.hasKey(REFERENCE)) return;
        int[] reference = settings.getIntArray(REFERENCE);
        if (reference.length != 3) throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
        BlockPos relative = new BlockPos(reference[0], reference[1], reference[2]);
        BlueprintData.Cell target = data.cellAt(relative);
        if (target == null || target.air() || !"gt".equals(target.settings.getString("adapter")))
            throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
        BlockPos destination = data.place(relative, origin, turns);
        NBTTagCompound copied = settings.getCompoundTag("copied");
        copied.setInteger("masterX", destination.x);
        copied.setInteger("masterY", destination.y);
        copied.setInteger("masterZ", destination.z);
    }

    static void finish(TileEntity tile, NBTTagCompound settings) {
        if (!matches(settings) || !settings.getCompoundTag("copied")
            .getBoolean("masterSet")) return;
        if (!(tile instanceof BaseMetaTileEntity base))
            throw new IllegalArgumentException("factoryautomation.blueprint.placement");
        BlockPos master = master(settings.getCompoundTag("copied"));
        // An external source can be unloaded. Preserve its binding without loading its chunk.
        if (master.y < 0 || master.y >= tile.getWorldObj()
            .getHeight()
            || !tile.getWorldObj()
                .blockExists(master.x, master.y, master.z)) {
            if (settings.hasKey(REFERENCE)) throw BlueprintState.error("unloaded", master);
            return;
        }
        reconnect(base.getMetaTileEntity(), settings);
        tile.markDirty();
    }

    static void reconnect(Object machine, NBTTagCompound settings) {
        if (!matches(settings) || !settings.getCompoundTag("copied")
            .getBoolean("masterSet")) return;
        if (machine == null) throw new IllegalArgumentException("factoryautomation.blueprint.placement");
        BlockPos master = master(settings.getCompoundTag("copied"));
        try {
            // This public method also restores the mirror's watcher forwarding. Do not set private fields.
            Object linked = machine.getClass()
                .getMethod("trySetMasterFromCoord", int.class, int.class, int.class)
                .invoke(machine, master.x, master.y, master.z);
            if (linked == null && settings.hasKey(REFERENCE))
                throw new IllegalArgumentException("factoryautomation.blueprint.placement");
        } catch (ReflectiveOperationException failure) {
            FactoryAutomation.LOG.error("Unable to reconnect ProgrammableHatches input mirror", failure);
            throw new IllegalArgumentException("factoryautomation.blueprint.placement", failure);
        }
    }

    static boolean restored(NBTTagCompound expected, NBTTagCompound actual) {
        return !matches(expected) || expected.getCompoundTag("copied")
            .equals(actual.getCompoundTag("copied"));
    }

    private static BlockPos master(NBTTagCompound copied) {
        for (String key : new String[] { "masterX", "masterY", "masterZ" })
            if (!copied.hasKey(key, 3)) throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
        return new BlockPos(copied.getInteger("masterX"), copied.getInteger("masterY"), copied.getInteger("masterZ"));
    }
}
