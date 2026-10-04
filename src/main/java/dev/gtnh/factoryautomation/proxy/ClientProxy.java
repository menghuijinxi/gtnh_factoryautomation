package dev.gtnh.factoryautomation.proxy;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.gui.ContainerUpgrade;
import dev.gtnh.factoryautomation.gui.GuiUpgrade;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

@SideOnly(Side.CLIENT)
public final class ClientProxy extends CommonProxy {

    @Override
    public Object createUpgradeScreen(BlockPos origin) {
        return new GuiUpgrade(new ContainerUpgrade(origin));
    }
}
