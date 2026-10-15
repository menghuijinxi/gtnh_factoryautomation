package dev.gtnh.factoryautomation.ae.wireless;

import java.util.ArrayList;
import java.util.Locale;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemDye;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.world.BlockEvent;

import appeng.api.util.AEColor;
import appeng.util.Platform;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;

public final class BlockNetworkAccessPoint extends BlockContainer {

    @SideOnly(Side.CLIENT)
    private IIcon[] colorIcons;
    @SideOnly(Side.CLIENT)
    private IIcon[] onlineColorIcons;

    public BlockNetworkAccessPoint() {
        super(Material.iron);
        setBlockName("factoryautomation.network_access_point");
        setBlockTextureName("factoryautomation:network_access_point/off_transparent");
        setHardness(2.5F);
        setResistance(10);
        setHarvestLevel("wrench", 0);
        setCreativeTab(CreativeTabs.tabRedstone);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new TileNetworkAccessPoint();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister register) {
        colorIcons = new IIcon[AEColor.values().length];
        onlineColorIcons = new IIcon[AEColor.values().length];
        for (AEColor color : AEColor.values()) {
            String suffix = color.name()
                .toLowerCase(Locale.ROOT);
            colorIcons[color.ordinal()] = register.registerIcon("factoryautomation:network_access_point/off_" + suffix);
            onlineColorIcons[color.ordinal()] = register
                .registerIcon("factoryautomation:network_access_point/on_" + suffix);
        }
        blockIcon = colorIcons[AEColor.Transparent.ordinal()];
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(IBlockAccess world, int x, int y, int z, int side) {
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof TileNetworkAccessPoint point)) return blockIcon;
        return (point.isOnline() ? onlineColorIcons : colorIcons)[point.getColor()
            .ordinal()];
    }

    @Override
    public int getLightValue(IBlockAccess world, int x, int y, int z) {
        return world.getTileEntity(x, y, z) instanceof TileNetworkAccessPoint point && point.isOnline() ? 6 : 0;
    }

    @Override
    public boolean recolourBlock(World world, int x, int y, int z, ForgeDirection side, int colour) {
        return colour >= 0 && colour < AEColor.values().length
            && world.getTileEntity(x, y, z) instanceof TileNetworkAccessPoint point
            && point.recolourBlock(side, AEColor.values()[colour], null);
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
        ItemStack held = player.getHeldItem();
        if (player.isSneaking() && Platform.isWrench(player, held, x, y, z)) {
            if (!world.isRemote) dismantle(world, x, y, z, player);
            return true;
        }
        if (held != null && held.getItem() instanceof ItemDye) {
            if (!world.isRemote && world.getTileEntity(x, y, z) instanceof TileNetworkAccessPoint point
                && point.recolourBlock(
                    ForgeDirection.getOrientation(side),
                    AEColor.values()[15 - (held.getItemDamage() & 15)],
                    player)
                && !player.capabilities.isCreativeMode) {
                if (--held.stackSize == 0)
                    player.inventory.setInventorySlotContents(player.inventory.currentItem, null);
                player.inventory.markDirty();
            }
            return true;
        }
        if (!world.isRemote) player.openGui(FactoryAutomation.instance, 3, world, x, y, z);
        return true;
    }

    private void dismantle(World world, int x, int y, int z, EntityPlayer player) {
        if (!(world.getTileEntity(x, y, z) instanceof TileNetworkAccessPoint point)
            || !world.canMineBlock(player, x, y, z)
            || !WirelessRuntime.permitted(point.getProxy(), player)) return;
        int metadata = world.getBlockMetadata(x, y, z);
        BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(x, y, z, world, this, metadata, player);
        MinecraftForge.EVENT_BUS.post(event);
        if (event.isCanceled()) return;
        ArrayList<ItemStack> drops = getDrops(world, x, y, z, metadata, 0);
        if (removedByPlayer(world, player, x, y, z, false)) Platform.spawnDrops(world, x, y, z, drops);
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
