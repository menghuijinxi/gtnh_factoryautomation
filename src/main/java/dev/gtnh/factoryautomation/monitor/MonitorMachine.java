package dev.gtnh.factoryautomation.monitor;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.metatileentity.IMetricsExporter;
import gregtech.api.interfaces.tileentity.IGregTechDeviceInformation;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.interfaces.tileentity.IMachineProgress;
import gregtech.api.metatileentity.implementations.MTEHatch;

public final class MonitorMachine {

    private static final Pattern FORMATTING = Pattern.compile("(?i)§[0-9a-fk-or]");

    public static NBTTagCompound snapshot(MachineDirectory.Entry entry, IGregTechTileEntity tile, boolean details) {
        NBTTagCompound tag = entry.location.save();
        tag.setString("id", entry.id.toString());
        tag.setString("name", entry.name);
        tag.setString("type", entry.type);
        tag.setLong("seen", entry.lastSeen);
        tag.setString("state", "dormant");
        if (tile == null) return tag;
        try {
            IMetaTileEntity machine = tile.getMetaTileEntity();
            if (machine == null) return tag;
            IMachineProgress progress = (IMachineProgress) tile;
            tag.setString(
                "state",
                progress.wasShutdown() ? "shutdown"
                    : !progress.isAllowedToWork() ? "disabled" : progress.isActive() ? "running" : "idle");
            tag.setBoolean("facility", machine instanceof MTEHatch);
            tag.setInteger("progress", Math.max(0, progress.getProgress()));
            tag.setInteger("duration", Math.max(0, progress.getMaxProgress()));
            tag.setLong("energy", Math.max(0, tile.getStoredEU()));
            tag.setLong("capacity", Math.max(0, tile.getEUCapacity()));
            ItemStack icon = machine.getStackForm(1);
            if (icon != null) tag.setTag("icon", icon.writeToNBT(new NBTTagCompound()));
            if (details) {
                List<String> lines = new ArrayList<>();
                if (progress.wasShutdown() && progress.getLastShutDownReason() != null) lines.add(
                    progress.getLastShutDownReason()
                        .getDisplayString());
                if (machine instanceof IMetricsExporter metrics) lines.addAll(metrics.reportMetrics());
                else if (tile.isGivingInformation()) {
                    java.util.Collections.addAll(lines, tile.getInfoData());
                    tile.getExtraInfoData(lines);
                }
                NBTTagList info = new NBTTagList();
                int bytes = 0;
                for (String line : lines) {
                    if (line == null || info.tagCount() >= 32 || bytes >= 8192) continue;
                    String text = FORMATTING.matcher(IGregTechDeviceInformation.decode(line))
                        .replaceAll("");
                    text = text.substring(0, Math.min(512, text.length()));
                    bytes += text.length();
                    info.appendTag(new NBTTagString(text));
                }
                tag.setTag("info", info);
            }
        } catch (RuntimeException | LinkageError failure) {
            tag.setString("state", "unknown");
            MonitorRuntime.failure("snapshot:" + entry.type, failure);
        }
        return tag;
    }

    private MonitorMachine() {}
}
