package dev.gtnh.factoryautomation.monitor;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;

import dev.gtnh.factoryautomation.FactoryAutomation;

/** A non-ticking anchor: the shared monitor service owns all machine data and history. */
public final class TileMonitor extends TileEntity {

    @Override
    public boolean canUpdate() {
        return false;
    }

    public boolean canUse(EntityPlayer player) {
        return worldObj != null && !isInvalid()
            && player.worldObj == worldObj
            && player.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) <= 64
            && worldObj.blockExists(xCoord, yCoord, zCoord)
            && worldObj.getBlock(xCoord, yCoord, zCoord) == FactoryAutomation.machineMonitorBlock
            && worldObj.getTileEntity(xCoord, yCoord, zCoord) == this;
    }
}
