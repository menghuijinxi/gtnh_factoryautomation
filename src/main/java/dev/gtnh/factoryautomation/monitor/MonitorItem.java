package dev.gtnh.factoryautomation.monitor;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import dev.gtnh.factoryautomation.FactoryAutomation;

/** Portable native monitoring computer; no network node or HTTP server is required. */
public final class MonitorItem extends Item {

    public static final int GUI = 10;

    public MonitorItem() {
        setUnlocalizedName("factoryautomation.machine_monitor");
        setTextureName("factoryautomation:storage_diagnostic");
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.tabTools);
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (!world.isRemote) player.openGui(FactoryAutomation.instance, GUI, world, 0, 0, 0);
        return stack;
    }
}
