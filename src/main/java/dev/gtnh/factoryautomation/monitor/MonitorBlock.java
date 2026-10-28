package dev.gtnh.factoryautomation.monitor;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;

/** Placed access terminal; authorization and accounting belong to the viewer, never to this block. */
public final class MonitorBlock extends BlockContainer {

    public static final int GUI = 11;
    private static final int[] FRONTS = { 2, 5, 3, 4 };
    @SideOnly(Side.CLIENT)
    private IIcon front;

    public MonitorBlock() {
        super(Material.iron);
        setBlockName("factoryautomation.machine_monitor_block");
        setBlockTextureName("factoryautomation:machine_monitor_case");
        setHardness(2.5F);
        setResistance(10);
        setStepSound(soundTypeMetal);
        setCreativeTab(CreativeTabs.tabRedstone);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new TileMonitor();
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        if (!world.isRemote) world.setBlockMetadataWithNotify(
            x,
            y,
            z,
            FRONTS[MathHelper.floor_double(placer.rotationYaw * 4.0 / 360.0 + 0.5) & 3],
            2);
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        if (!world.isRemote && world.getTileEntity(x, y, z) instanceof TileMonitor tile && tile.canUse(player))
            player.openGui(FactoryAutomation.instance, GUI, world, x, y, z);
        return true;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister register) {
        super.registerBlockIcons(register);
        front = register.registerIcon("factoryautomation:machine_monitor_front");
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int metadata) {
        int facing = metadata >= 2 && metadata <= 5 ? metadata : 3;
        return side == facing ? front : blockIcon;
    }
}
