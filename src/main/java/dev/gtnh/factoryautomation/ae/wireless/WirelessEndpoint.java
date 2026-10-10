package dev.gtnh.factoryautomation.ae.wireless;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;

import appeng.me.helpers.AENetworkProxy;

/** A single wireless AE node, regardless of whether its inventory belongs to GT or AE. */
public interface WirelessEndpoint {

    TileEntity tile();

    AENetworkProxy proxy();

    UUID owner();

    boolean loaded();

    default boolean energyOnly() {
        return false;
    }

    void openGui(EntityPlayer player);
}
