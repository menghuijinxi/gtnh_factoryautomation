package dev.gtnh.factoryautomation.item;

import java.util.List;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;

public final class StorageDiagnosticItem extends Item {

    public static final int GUI = 9;

    public StorageDiagnosticItem() {
        setUnlocalizedName("factoryautomation.storage_diagnostic");
        setTextureName(FactoryAutomation.MOD_ID + ":storage_diagnostic");
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.tabTools);
    }

    @Override
    public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        if (world.isRemote) return false;
        player.openGui(FactoryAutomation.instance, GUI, world, x, y, z);
        return true;
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (!world.isRemote) player.addChatMessage(new ChatComponentTranslation("factoryautomation.diagnostic.hint"));
        return stack;
    }

    @Override
    public boolean doesSneakBypassUse(World world, int x, int y, int z, EntityPlayer player) {
        return true;
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings("rawtypes")
    public void addInformation(ItemStack stack, EntityPlayer player, List lines, boolean advanced) {
        lines.add(StatCollector.translateToLocal("factoryautomation.diagnostic.hint"));
        lines.add(StatCollector.translateToLocal("factoryautomation.diagnostic.tooltip"));
    }
}
