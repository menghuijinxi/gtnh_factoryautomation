package dev.gtnh.factoryautomation.ae.web;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;

public final class ContainerWebInterface extends Container {

    public final TileWebInterface tile;

    public ContainerWebInterface(TileWebInterface tile) {
        this.tile = tile;
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return tile != null && !tile.isInvalid()
            && player.getDistanceSq(tile.xCoord + .5, tile.yCoord + .5, tile.zCoord + .5) <= 64
            && (tile.getWorldObj().isRemote || WebContent.configure(tile, player));
    }

    @Override
    public boolean enchantItem(EntityPlayer player, int action) {
        if (!canInteractWith(player)) return false;
        tile.settings(player, action);
        return true;
    }
}
