package dev.gtnh.factoryautomation.ae.wireless;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;

import appeng.me.helpers.AENetworkProxy;
import gregtech.api.metatileentity.MetaTileEntity;

/** Keep GT ownership and replacement checks at the GT boundary, not in the common AE connection scheduler. */
public final class WirelessGtEndpoint implements WirelessEndpoint {

    private final MetaTileEntity hatch;

    public WirelessGtEndpoint(MetaTileEntity hatch) {
        this.hatch = hatch;
    }

    @Override
    public TileEntity tile() {
        return (TileEntity) hatch.getBaseMetaTileEntity();
    }

    @Override
    public AENetworkProxy proxy() {
        return hatch.getProxy();
    }

    @Override
    public UUID owner() {
        return hatch.getBaseMetaTileEntity()
            .getOwnerUuid();
    }

    @Override
    public boolean loaded() {
        return WirelessRuntime.loaded(tile()) && hatch.getBaseMetaTileEntity()
            .getMetaTileEntity() == hatch;
    }

    @Override
    public void openGui(EntityPlayer player) {
        hatch.openGui(player);
    }
}
