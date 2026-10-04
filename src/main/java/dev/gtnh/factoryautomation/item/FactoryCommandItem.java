package dev.gtnh.factoryautomation.item;

import java.util.List;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;

public final class FactoryCommandItem extends Item {

    public FactoryCommandItem() {
        setUnlocalizedName("factoryautomation.command");
        setTextureName(FactoryAutomation.MOD_ID + ":command");
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.tabTools);
    }

    @Override
    public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        // Returning true on the client would prevent vanilla from sending the right-click packet.
        if (world.isRemote) return false;
        if (FactoryAutomation.instance.getUpgrades() != null) {
            player.openGui(FactoryAutomation.instance, 0, world, x, y, z);
        }
        return true;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean advanced) {
        lines.add(StatCollector.translateToLocal("factoryautomation.item.tooltip"));
        lines.add(StatCollector.translateToLocal("factoryautomation.item.materials"));
    }
}
