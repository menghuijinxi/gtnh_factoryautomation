package dev.gtnh.factoryautomation.ae.wireless;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.networking.IGridNode;
import appeng.api.util.AECableType;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketPartInteraction;
import appeng.me.helpers.AENetworkProxy;
import appeng.parts.AEBasePart;
import appeng.tile.TileEvent;
import appeng.tile.events.TileEventType;
import appeng.tile.networking.TileCableBus;
import appeng.util.SettingsFrom;

/** A fixed one-part AE host without a center cable; there is no internal edge to a physical AE grid. */
public final class TileWirelessBus extends TileCableBus implements WirelessDevice {

    private final WirelessAEState wireless = new WirelessAEState(this);

    @Override
    public WirelessAEState wirelessState() {
        return wireless;
    }

    public AEBasePart part() {
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (getCableBus().getPart(side) instanceof AEBasePart part) return part;
        }
        return null;
    }

    public AENetworkProxy partProxy() {
        return part() == null ? null : part().getProxy();
    }

    /** Keep the native wrench request, but replace its part-only teardown with a whole wireless block teardown. */
    public boolean dismantle(EntityPlayer player, ForgeDirection side) {
        AEBasePart part = part();
        World world = getWorldObj();
        if (world == null || world.getTileEntity(xCoord, yCoord, zCoord) != this
            || part == null
            || part.getSide() != side
            || !(getBlockType() instanceof BlockWirelessDevice block)) return false;
        if (world.isRemote) {
            NetworkHandler.instance.sendToServer(
                new PacketPartInteraction(
                    xCoord,
                    yCoord,
                    zCoord,
                    side,
                    true,
                    true,
                    Vec3.createVectorHelper(0.5, 0.5, 0.5)));
        } else if (!block.dismantle(world, xCoord, yCoord, zCoord, player)) return false;
        player.swingItem();
        return true;
    }

    public boolean face(ForgeDirection side) {
        AEBasePart current = part();
        if (side == ForgeDirection.UNKNOWN || current == null || getWorldObj().isRemote) return false;
        if (current.getSide() == side) return true;
        wireless.binding()
            .disconnect();
        NBTTagCompound state = new NBTTagCompound();
        current.writeToNBT(state);
        ItemStack definition = current.getItemStack()
            .copy();
        getCableBus().removePart(current.getSide(), true);
        ForgeDirection added = getCableBus().addPart(definition, side, null);
        if (added == null) throw new IllegalStateException("Fixed wireless bus cannot restore its native part");
        part().readFromNBT(state);
        getCableBus().onNeighborChanged();
        markForSave();
        markForUpdate();
        notifyNeighbors();
        return true;
    }

    @Override
    public IGridNode getGridNode(ForgeDirection side) {
        return null;
    }

    @Override
    public AECableType getCableConnectionType(ForgeDirection side) {
        return AECableType.NONE;
    }

    @Override
    public boolean canAddPart(ItemStack stack, ForgeDirection side) {
        return false;
    }

    @Override
    public ForgeDirection addPart(ItemStack stack, ForgeDirection side, EntityPlayer player) {
        return null;
    }

    @Override
    protected void updateTileSetting() {} // Keep the wireless host and its persistent identity.

    @Override
    public boolean requiresTESR() {
        return false;
    }

    @Override
    public void onPlacement(ItemStack stack, EntityPlayer player, int side) {
        BlockWirelessDevice block = (BlockWirelessDevice) getBlockType();
        if (part() == null) getCableBus().addPart(
            block.type()
                .original(),
            ForgeDirection.getOrientation(side)
                .getOpposite(),
            player);
        if (part() != null && stack.hasTagCompound())
            part().uploadSettings(SettingsFrom.DISMANTLE_ITEM, stack.getTagCompound());
        wireless.placed(stack, player);
        markForUpdate();
    }

    @Override
    public void onReady() {
        super.onReady();
        wireless.ready();
    }

    @TileEvent(TileEventType.WORLD_NBT_READ)
    public void readWireless(NBTTagCompound tag) {
        wireless.read(tag);
    }

    @TileEvent(TileEventType.WORLD_NBT_WRITE)
    public void writeWireless(NBTTagCompound tag) {
        wireless.write(tag);
    }

    @Override
    public NBTTagCompound downloadSettings(SettingsFrom from) {
        return wireless.settings(part() == null ? null : part().downloadSettings(from), from);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void getDrops(World world, int x, int y, int z, List drops) {
        if (part() != null) part().getDrops(drops, false);
    }

    @Override
    public void getNoDrops(World world, int x, int y, int z, List<ItemStack> drops) {
        getDrops(world, x, y, z, drops);
    }

    @Override
    public void invalidate() {
        wireless.binding()
            .disconnect();
        super.invalidate();
    }

    @Override
    public void onChunkUnload() {
        wireless.binding()
            .disconnect();
        super.onChunkUnload();
    }
}
