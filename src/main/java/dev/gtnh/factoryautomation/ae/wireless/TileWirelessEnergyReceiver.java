package dev.gtnh.factoryautomation.ae.wireless;

import java.util.EnumSet;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.config.Actionable;
import appeng.api.networking.GridFlags;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergyGridProvider;
import appeng.api.util.AECableType;
import appeng.tile.TileEvent;
import appeng.tile.events.TileEventType;
import appeng.tile.grid.AENetworkTile;
import appeng.util.SettingsFrom;

/** The only physical node belongs to the child network. The numbered source is never connected to it. */
public final class TileWirelessEnergyReceiver extends AENetworkTile implements WirelessDevice, IEnergyGridProvider {

    private final WirelessAEState wireless = new WirelessAEState(this);
    private final WirelessEnergyTransfer energy = new WirelessEnergyTransfer(
        () -> wireless.binding()
            .energySource(),
        () -> worldObj == null ? 0 : worldObj.getTotalWorldTime());

    public TileWirelessEnergyReceiver() {
        getProxy().setIdlePowerUsage(0);
        getProxy().setFlags(GridFlags.CANNOT_CARRY);
        getProxy().setValidSides(EnumSet.complementOf(EnumSet.of(ForgeDirection.UNKNOWN)));
    }

    @Override
    public WirelessAEState wirelessState() {
        return wireless;
    }

    @Override
    protected ItemStack getItemFromTile(Object obj) {
        return WirelessAEType.ENERGY_RECEIVER.stack();
    }

    @Override
    public AECableType getCableConnectionType(ForgeDirection side) {
        return AECableType.COVERED;
    }

    @Override
    public boolean canBeRotated() {
        return false;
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
    public void onReady() {
        super.onReady();
        wireless.ready();
    }

    @Override
    public void onPlacement(ItemStack stack, EntityPlayer player, int side) {
        super.onPlacement(stack, player, side);
        wireless.placed(stack, player);
    }

    @Override
    public NBTTagCompound downloadSettings(SettingsFrom from) {
        return wireless.settings(super.downloadSettings(from), from);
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

    @Override
    public double extractAEPower(double amount, Actionable mode, Set<IEnergyGrid> seen) {
        return energy.extractAEPower(amount, mode, seen);
    }

    @Override
    public double injectAEPower(double amount, Actionable mode, Set<IEnergyGrid> seen) {
        return energy.injectAEPower(amount, mode, seen);
    }

    @Override
    public double getEnergyDemand(double amount, Set<IEnergyGrid> seen) {
        return energy.getEnergyDemand(amount, seen);
    }

    @Override
    public boolean calculateInfiniteStore(boolean currentInfinite, Set<IEnergyGrid> seen) {
        return energy.calculateInfiniteStore(currentInfinite, seen);
    }

    public double transferRate() {
        return energy.transferRate();
    }

    void resetMeter() {
        energy.resetMeter();
    }
}
