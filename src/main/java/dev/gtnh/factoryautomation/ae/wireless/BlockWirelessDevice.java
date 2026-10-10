package dev.gtnh.factoryautomation.ae.wireless;

import java.util.ArrayList;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.world.BlockEvent;

import appeng.core.sync.GuiBridge;
import appeng.tile.AEBaseTile;
import appeng.util.Platform;
import appeng.util.SettingsFrom;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;

/** Full blocks using native AE inventories and a fixed native bus part where AE has no full-block equivalent. */
public final class BlockWirelessDevice extends BlockContainer {

    private final WirelessAEType type;
    @SideOnly(Side.CLIENT)
    private IIcon busFace;

    public BlockWirelessDevice(WirelessAEType type) {
        super(Material.iron);
        this.type = type;
        setBlockName("factoryautomation." + type.registryName);
        setBlockTextureName("appliedenergistics2:BlockDriveSide");
        setHardness(2.5F);
        setResistance(10);
        setCreativeTab(CreativeTabs.tabRedstone);
    }

    public WirelessAEType type() {
        return type;
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        try {
            return type.tileClass.getDeclaredConstructor()
                .newInstance();
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot create wireless " + type, error);
        }
    }

    @Override
    public int onBlockPlaced(World world, int x, int y, int z, int side, float hitX, float hitY, float hitZ,
        int metadata) {
        return side;
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        if (!(placer instanceof EntityPlayer player) || !(world.getTileEntity(x, y, z) instanceof AEBaseTile tile))
            return;
        int side = world.getBlockMetadata(x, y, z);
        if (!type.bus()) {
            ForgeDirection[] facing = { ForgeDirection.NORTH, ForgeDirection.EAST, ForgeDirection.SOUTH,
                ForgeDirection.WEST };
            if (type == WirelessAEType.DRIVE || type == WirelessAEType.CHEST) tile.setOrientation(
                facing[MathHelper.floor_double(player.rotationYaw * 4 / 360 + 0.5) & 3],
                ForgeDirection.UP);
        }
        if (stack.hasDisplayName()) tile.setName(stack.getDisplayName());
        if (!world.isRemote) tile.onPlacement(stack, player, side);
    }

    public void openNativeGui(EntityPlayer player, TileEntity tile) {
        if (tile instanceof TileWirelessBus bus && bus.part() != null) {
            Platform.openGUI(
                player,
                tile,
                bus.part()
                    .getSide(),
                type == WirelessAEType.STORAGE_BUS ? GuiBridge.GUI_STORAGEBUS : GuiBridge.GUI_BUS);
        } else {
            GuiBridge gui = type == WirelessAEType.DRIVE ? GuiBridge.GUI_DRIVE
                : type == WirelessAEType.CHEST ? GuiBridge.GUI_CHEST : GuiBridge.GUI_INTERFACE;
            Platform.openGUI(player, tile, ForgeDirection.UNKNOWN, gui);
        }
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof WirelessDevice)) return false;
        if (player.isSneaking()) {
            if (!world.isRemote && Platform.isWrench(player, player.getHeldItem(), x, y, z)) {
                BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(
                    x,
                    y,
                    z,
                    world,
                    this,
                    world.getBlockMetadata(x, y, z),
                    player);
                MinecraftForge.EVENT_BUS.post(event);
                if (!event.isCanceled() && world.canMineBlock(player, x, y, z)) {
                    ItemStack drop = getDrops(world, x, y, z, 0, 0).get(0);
                    if (world.setBlockToAir(x, y, z) && !player.inventory.addItemStackToInventory(drop))
                        player.entityDropItem(drop, 0);
                }
            } else if (!world.isRemote) player.openGui(FactoryAutomation.instance, 3, world, x, y, z);
            return true;
        }
        if (world.isRemote) return true;
        if (tile instanceof TileWirelessBus bus && bus.part() != null) bus.part()
            .onActivate(player, Vec3.createVectorHelper(hitX, hitY, hitZ));
        else type.originalBlock()
            .onBlockActivated(world, x, y, z, player, side, hitX, hitY, hitZ);
        return true;
    }

    @Override
    public void onNeighborBlockChange(World world, int x, int y, int z, Block neighbor) {
        if (world.getTileEntity(x, y, z) instanceof TileWirelessBus bus) bus.getCableBus()
            .onNeighborChanged();
        else type.originalBlock()
            .onNeighborBlockChange(world, x, y, z, neighbor);
    }

    @Override
    public boolean rotateBlock(World world, int x, int y, int z, ForgeDirection axis) {
        if (type.bus()) return world.getTileEntity(x, y, z) instanceof TileWirelessBus bus && bus.face(axis);
        return type.originalBlock()
            .rotateBlock(world, x, y, z, axis);
    }

    @Override
    public ForgeDirection[] getValidRotations(World world, int x, int y, int z) {
        return ForgeDirection.VALID_DIRECTIONS;
    }

    @Override
    public boolean removedByPlayer(World world, EntityPlayer player, int x, int y, int z, boolean willHarvest) {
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
        ItemStack drop = new ItemStack(this);
        if (world.getTileEntity(x, y, z) instanceof AEBaseTile tile) {
            NBTTagCompound settings = tile.downloadSettings(SettingsFrom.DISMANTLE_ITEM);
            if (settings != null) drop.setTagCompound(settings);
        }
        drops.add(drop);
        return drops;
    }

    @Override
    public void breakBlock(World world, int x, int y, int z, Block oldBlock, int metadata) {
        if (!world.isRemote && world.getTileEntity(x, y, z) instanceof AEBaseTile tile) {
            ArrayList<ItemStack> drops = new ArrayList<>();
            tile.getDrops(world, x, y, z, drops);
            Platform.spawnDrops(world, x, y, z, drops);
        }
        super.breakBlock(world, x, y, z, oldBlock, metadata);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderType() {
        return type == WirelessAEType.DRIVE ? dev.gtnh.factoryautomation.client.WirelessDriveRenderer.RENDER_ID : 0;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister registry) {
        super.registerBlockIcons(registry);
        if (type.bus()) busFace = registry.registerIcon("appliedenergistics2:" + type.busTexture);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int metadata) {
        if (!type.bus()) return type.originalBlock()
            .getIcon(side, 0);
        return side == ForgeDirection.getOrientation(metadata)
            .getOpposite()
            .ordinal() ? busFace : blockIcon;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(IBlockAccess world, int x, int y, int z, int side) {
        if (!type.bus()) return type.originalBlock()
            .getIcon(world, x, y, z, side);
        if (world.getTileEntity(x, y, z) instanceof TileWirelessBus bus && bus.part() != null) return side == bus.part()
            .getSide()
            .ordinal() ? busFace : blockIcon;
        return getIcon(side, world.getBlockMetadata(x, y, z));
    }
}
