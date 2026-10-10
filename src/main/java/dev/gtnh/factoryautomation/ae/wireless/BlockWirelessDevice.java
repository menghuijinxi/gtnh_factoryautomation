package dev.gtnh.factoryautomation.ae.wireless;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IIcon;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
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

/** Native AE devices, with a fixed thin part host and native inventories for full blocks. */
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
        if (type.bus()) setLightOpacity(0);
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
            if (type == WirelessAEType.DRIVE || type == WirelessAEType.CHEST || type == WirelessAEType.IO_PORT)
                tile.setOrientation(
                    facing[MathHelper.floor_double(player.rotationYaw * 4 / 360 + 0.5) & 3],
                    ForgeDirection.UP);
        }
        if (stack.hasDisplayName()) tile.setName(stack.getDisplayName());
        if (!world.isRemote) tile.onPlacement(stack, player, side);
    }

    public void openNativeGui(EntityPlayer player, TileEntity tile) {
        if (type == WirelessAEType.ENERGY_RECEIVER) {
            player.openGui(FactoryAutomation.instance, 3, tile.getWorldObj(), tile.xCoord, tile.yCoord, tile.zCoord);
        } else if (tile instanceof TileWirelessBus bus && bus.part() != null) {
            Platform.openGUI(
                player,
                tile,
                bus.part()
                    .getSide(),
                switch (type) {
                case INTERFACE_PART, DUAL_INTERFACE_PART -> GuiBridge.GUI_INTERFACE;
                case STORAGE_BUS, FLUID_STORAGE_BUS -> GuiBridge.GUI_STORAGEBUS;
                default -> GuiBridge.GUI_BUS;
            });
        } else {
            GuiBridge gui = type == WirelessAEType.DRIVE ? GuiBridge.GUI_DRIVE
                : type == WirelessAEType.CHEST ? GuiBridge.GUI_CHEST
                    : type == WirelessAEType.IO_PORT ? GuiBridge.GUI_IOPORT : GuiBridge.GUI_INTERFACE;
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
                dismantle(world, x, y, z, player);
            } else if (!world.isRemote) player.openGui(FactoryAutomation.instance, 3, world, x, y, z);
            return true;
        }
        if (world.isRemote) return true;
        if (type == WirelessAEType.ENERGY_RECEIVER) openNativeGui(player, tile);
        else if (tile instanceof TileWirelessBus bus && bus.part() != null) bus.part()
            .onActivate(player, Vec3.createVectorHelper(hitX, hitY, hitZ));
        else type.originalBlock()
            .onBlockActivated(world, x, y, z, player, side, hitX, hitY, hitZ);
        return true;
    }

    /** Both vanilla block activation and AE's earlier part-wrench packet must remove the same wireless device. */
    public boolean dismantle(World world, int x, int y, int z, EntityPlayer player) {
        if (world.isRemote || !(world.getTileEntity(x, y, z) instanceof WirelessDevice)) return false;
        BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(
            x,
            y,
            z,
            world,
            this,
            world.getBlockMetadata(x, y, z),
            player);
        MinecraftForge.EVENT_BUS.post(event);
        if (event.isCanceled() || !world.canMineBlock(player, x, y, z)) return false;
        ItemStack drop = getDrops(world, x, y, z, 0, 0).get(0);
        if (!world.setBlockToAir(x, y, z)) return false;
        if (!player.inventory.addItemStackToInventory(drop)) player.entityDropItem(drop, 0);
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
    public boolean isOpaqueCube() {
        return type != null && !type.bus();
    }

    @Override
    public boolean renderAsNormalBlock() {
        return !type.bus();
    }

    @Override
    public boolean isNormalCube(IBlockAccess world, int x, int y, int z) {
        return !type.bus();
    }

    @Override
    public boolean isSideSolid(IBlockAccess world, int x, int y, int z, ForgeDirection side) {
        return !type.bus() && super.isSideSolid(world, x, y, z, side);
    }

    private List<AxisAlignedBB> busBoxes(IBlockAccess world, int x, int y, int z, Entity entity, boolean visual) {
        if (!(world.getTileEntity(x, y, z) instanceof TileWirelessBus bus) || bus.part() == null)
            return java.util.Collections.emptyList();
        return WirelessBusGeometry.boxes(
            bus.part(),
            bus.part()
                .getSide(),
            entity,
            visual);
    }

    @Override
    public void setBlockBoundsBasedOnState(IBlockAccess world, int x, int y, int z) {
        if (!type.bus()) {
            setBlockBounds(0, 0, 0, 1, 1, 1);
            return;
        }
        AxisAlignedBB bounds = WirelessBusGeometry.bounds(busBoxes(world, x, y, z, null, true));
        setBlockBounds(
            (float) bounds.minX,
            (float) bounds.minY,
            (float) bounds.minZ,
            (float) bounds.maxX,
            (float) bounds.maxY,
            (float) bounds.maxZ);
    }

    @Override
    public AxisAlignedBB getCollisionBoundingBoxFromPool(World world, int x, int y, int z) {
        if (!type.bus()) return super.getCollisionBoundingBoxFromPool(world, x, y, z);
        return WirelessBusGeometry.bounds(busBoxes(world, x, y, z, null, false))
            .offset(x, y, z);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void addCollisionBoxesToList(World world, int x, int y, int z, AxisAlignedBB mask, List boxes,
        Entity entity) {
        if (!type.bus()) {
            super.addCollisionBoxesToList(world, x, y, z, mask, boxes, entity);
            return;
        }
        for (AxisAlignedBB box : busBoxes(world, x, y, z, entity, false)) {
            AxisAlignedBB positioned = box.copy()
                .offset(x, y, z);
            if (mask.intersectsWith(positioned)) boxes.add(positioned);
        }
    }

    @Override
    public MovingObjectPosition collisionRayTrace(World world, int x, int y, int z, Vec3 from, Vec3 to) {
        return type.bus() ? WirelessBusGeometry.trace(busBoxes(world, x, y, z, null, true), x, y, z, from, to)
            : super.collisionRayTrace(world, x, y, z, from, to);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public AxisAlignedBB getSelectedBoundingBoxFromPool(World world, int x, int y, int z) {
        return type.bus() ? WirelessBusGeometry.bounds(busBoxes(world, x, y, z, null, true))
            .offset(x, y, z) : super.getSelectedBoundingBoxFromPool(world, x, y, z);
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
        if (type.bus()) return dev.gtnh.factoryautomation.client.WirelessBusRenderer.RENDER_ID;
        return type == WirelessAEType.DRIVE ? dev.gtnh.factoryautomation.client.WirelessDriveRenderer.RENDER_ID
            : type == WirelessAEType.IO_PORT ? dev.gtnh.factoryautomation.client.WirelessDriveRenderer.IO_RENDER_ID : 0;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderBlockPass() {
        return type.bus() ? appeng.api.AEApi.instance()
            .definitions()
            .blocks()
            .multiPart()
            .maybeBlock()
            .get()
            .getRenderBlockPass() : super.getRenderBlockPass();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public boolean canRenderInPass(int pass) {
        return type.bus() ? appeng.api.AEApi.instance()
            .definitions()
            .blocks()
            .multiPart()
            .maybeBlock()
            .get()
            .canRenderInPass(pass) : super.canRenderInPass(pass);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister registry) {
        super.registerBlockIcons(registry);
        if (type.bus()) busFace = registry
            .registerIcon(type.busTexture.contains(":") ? type.busTexture : "appliedenergistics2:" + type.busTexture);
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
