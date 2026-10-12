package dev.gtnh.factoryautomation.ae.web;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import dev.gtnh.factoryautomation.FactoryAutomation;

public final class BlockWebInterface extends BlockContainer {

    public BlockWebInterface() {
        super(Material.iron);
        setBlockName("factoryautomation.ae_web_interface");
        setBlockTextureName("factoryautomation:ae_web_interface");
        setHardness(2.5F);
        setResistance(10);
        setCreativeTab(CreativeTabs.tabRedstone);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new TileWebInterface();
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        if (!world.isRemote && placer instanceof EntityPlayer
            && world.getTileEntity(x, y, z) instanceof TileWebInterface)
            ((TileWebInterface) world.getTileEntity(x, y, z)).placed((EntityPlayer) placer);
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hx, float hy,
        float hz) {
        if (!world.isRemote && WebContent.configure((TileWebInterface) world.getTileEntity(x, y, z), player))
            player.openGui(FactoryAutomation.instance, 7, world, x, y, z);
        return true;
    }
}
