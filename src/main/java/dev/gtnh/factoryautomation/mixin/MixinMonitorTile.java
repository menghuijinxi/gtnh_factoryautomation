package dev.gtnh.factoryautomation.mixin;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.gtnh.factoryautomation.monitor.MonitorTileIdentity;
import gregtech.api.metatileentity.BaseMetaTileEntity;

@Mixin(value = BaseMetaTileEntity.class, remap = false)
public abstract class MixinMonitorTile implements MonitorTileIdentity {

    @Unique
    private UUID factoryautomation$monitorId;
    @Unique
    private String factoryautomation$monitorLocation;

    @Override
    public UUID factoryautomation$monitorIdentity() {
        BaseMetaTileEntity tile = (BaseMetaTileEntity) (Object) this;
        if (tile.getWorldObj() == null) return factoryautomation$monitorId;
        String location = tile.getWorldObj().provider.dimensionId + ":"
            + tile.xCoord
            + ":"
            + tile.yCoord
            + ":"
            + tile.zCoord;
        if (factoryautomation$monitorId == null || !location.equals(factoryautomation$monitorLocation)) {
            factoryautomation$monitorId = UUID.randomUUID();
            factoryautomation$monitorLocation = location;
            tile.markDirty();
        }
        return factoryautomation$monitorId;
    }

    @Inject(method = "writeToNBT", at = @At("TAIL"), remap = true)
    private void factoryautomation$save(NBTTagCompound tag, CallbackInfo callback) {
        if (factoryautomation$monitorId == null) return;
        tag.setString("factoryautomationMonitorId", factoryautomation$monitorId.toString());
        tag.setString("factoryautomationMonitorLocation", factoryautomation$monitorLocation);
    }

    @Inject(method = "readFromNBT", at = @At("TAIL"), remap = true)
    private void factoryautomation$load(NBTTagCompound tag, CallbackInfo callback) {
        factoryautomation$monitorLocation = tag.getString("factoryautomationMonitorLocation");
        factoryautomation$monitorId = null;
        if (tag.hasKey("factoryautomationMonitorId", 8)) {
            try {
                factoryautomation$monitorId = UUID.fromString(tag.getString("factoryautomationMonitorId"));
            } catch (IllegalArgumentException invalid) {
                // Recover only the monitor identity; native machine data remains loadable.
            }
        }
    }
}
