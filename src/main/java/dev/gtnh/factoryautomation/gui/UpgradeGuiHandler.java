package dev.gtnh.factoryautomation.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;

import cpw.mods.fml.common.network.IGuiHandler;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

public final class UpgradeGuiHandler implements IGuiHandler {

    @Override
    public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id != 0 || !(player instanceof EntityPlayerMP) || FactoryAutomation.instance.getUpgrades() == null)
            return null;
        return new ContainerUpgrade(
            (EntityPlayerMP) player,
            FactoryAutomation.instance.getUpgrades(),
            new BlockPos(x, y, z));
    }

    @Override
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        return id == 0 ? FactoryAutomation.proxy.createUpgradeScreen(new BlockPos(x, y, z)) : null;
    }
}
