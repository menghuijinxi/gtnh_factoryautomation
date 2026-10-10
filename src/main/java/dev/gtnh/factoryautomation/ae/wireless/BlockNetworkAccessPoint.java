package dev.gtnh.factoryautomation.ae.wireless;

import java.util.ArrayList;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import dev.gtnh.factoryautomation.FactoryAutomation;

public final class BlockNetworkAccessPoint extends BlockContainer {

    public BlockNetworkAccessPoint() {
        super(Material.iron);
        setBlockName("factoryautomation.network_access_point");
        setBlockTextureName("appliedenergistics2:Wireless/BlockWirelessConnectorOffTransparent");
        setHardness(2.5F);
        setResistance(10);
        setCreativeTab(CreativeTabs.tabRedstone);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new TileNetworkAccessPoint();
    }

    @Override
    public void breakBlock(World world, int x, int y, int z, Block oldBlock, int metadata) {
        if (!world.isRemote && world.getTileEntity(x, y, z) instanceof TileNetworkAccessPoint access) access.broken();
        super.breakBlock(world, x, y, z, oldBlock, metadata);
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack item) {
        if (!world.isRemote && placer instanceof EntityPlayer
            && world.getTileEntity(x, y, z) instanceof TileNetworkAccessPoint access) {
            access.placed((EntityPlayer) placer, item);
        }
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        if (!world.isRemote) player.openGui(FactoryAutomation.instance, 3, world, x, y, z);
        return true;
    }

    @Override
    public boolean removedByPlayer(World world, EntityPlayer player, int x, int y, int z, boolean willHarvest) {
        // Creative does not call harvestBlock, so it cannot use the deferred removal needed for NBT drops.
        if (player != null && player.capabilities.isCreativeMode) return world.setBlockToAir(x, y, z);
        return willHarvest || super.removedByPlayer(world, player, x, y, z, false);
    }

    @Override
    public void harvestBlock(World world, EntityPlayer player, int x, int y, int z, int metadata) {
        super.harvestBlock(world, player, x, y, z, metadata);
        world.setBlockToAir(x, y, z);
    }

    @Override
    public ArrayList<ItemStack> getDrops(World world, int x, int y, int z, int metadata, int fortune) {
        ArrayList<ItemStack> drops = new ArrayList<>();
        TileEntity tile = world.getTileEntity(x, y, z);
        drops
            .add(tile instanceof TileNetworkAccessPoint ? ((TileNetworkAccessPoint) tile).drop() : new ItemStack(this));
        return drops;
    }
}
