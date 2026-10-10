package dev.gtnh.factoryautomation.gui;

import net.minecraft.tileentity.TileEntity;

import appeng.container.AEBaseContainer;
import appeng.parts.AEBasePart;

public final class WirelessAEGui {

    private WirelessAEGui() {}

    public static TileEntity tile(AEBaseContainer container) {
        Object target = container.getTarget();
        if (target instanceof TileEntity tile) return tile;
        return target instanceof AEBasePart part ? part.getTile() : null;
    }
}
