package dev.gtnh.factoryautomation.machineweb;

import java.util.List;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.IIconContainer;

public final class MachineWebItem extends Item implements IIconContainer {

    public MachineWebItem() {
        setUnlocalizedName("factoryautomation.machine_web_cover");
        setTextureName("factoryautomation:machine_web_cover");
        setCreativeTab(CreativeTabs.tabRedstone);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister register) {
        itemIcon = register.registerIcon(getIconString());
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon() {
        return itemIcon;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getOverlayIcon() {
        return null;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ResourceLocation getTextureFile() {
        return TextureMap.locationItemsTexture;
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public void addInformation(ItemStack stack, EntityPlayer player, List lines, boolean advanced) {
        lines.add(StatCollector.translateToLocal("factoryautomation.machine_web.tooltip"));
        lines.add(StatCollector.translateToLocal("factoryautomation.machine_web.access"));
        lines.add(StatCollector.translateToLocal("factoryautomation.machine_web.screwdriver"));
    }
}
