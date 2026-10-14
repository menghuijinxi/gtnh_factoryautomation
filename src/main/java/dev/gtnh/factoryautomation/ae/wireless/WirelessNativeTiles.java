package dev.gtnh.factoryautomation.ae.wireless;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import com.glodblock.github.common.tile.TileFluidInterface;

import appeng.api.util.AECableType;
import appeng.tile.TileEvent;
import appeng.tile.events.TileEventType;
import appeng.tile.misc.TileInterface;
import appeng.tile.storage.TileChest;
import appeng.tile.storage.TileDrive;
import appeng.tile.storage.TileIOPort;
import appeng.util.SettingsFrom;

/** Native AE inventory implementations with only ownership, binding and cable isolation added. */
public final class WirelessNativeTiles {

    private WirelessNativeTiles() {}

    public static final class IOPort extends TileIOPort implements WirelessDevice {

        private final WirelessAEState wireless = new WirelessAEState(this);

        public IOPort() {
            getProxy().setValidSides(java.util.EnumSet.noneOf(ForgeDirection.class));
        }

        @Override
        public WirelessAEState wirelessState() {
            return wireless;
        }

        @Override
        protected ItemStack getItemFromTile(Object obj) {
            return WirelessAEType.IO_PORT.stack();
        }

        @Override
        public AECableType getCableConnectionType(ForgeDirection side) {
            return AECableType.NONE;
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
    }

    public static final class Interface extends TileInterface implements WirelessDevice {

        private final WirelessAEState wireless = new WirelessAEState(this);

        public Interface() {
            getProxy().setValidSides(java.util.EnumSet.noneOf(ForgeDirection.class));
        }

        @Override
        public WirelessAEState wirelessState() {
            return wireless;
        }

        @Override
        protected ItemStack getItemFromTile(Object obj) {
            return WirelessAEType.INTERFACE.stack();
        }

        @Override
        public AECableType getCableConnectionType(ForgeDirection side) {
            return AECableType.NONE;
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
    }

    public static final class DualInterface extends TileFluidInterface implements WirelessDevice {

        private final WirelessAEState wireless = new WirelessAEState(this);

        public DualInterface() {
            getProxy().setValidSides(java.util.EnumSet.noneOf(ForgeDirection.class));
        }

        @Override
        public WirelessAEState wirelessState() {
            return wireless;
        }

        @Override
        protected ItemStack getItemFromTile(Object obj) {
            return WirelessAEType.DUAL_INTERFACE.stack();
        }

        @Override
        public AECableType getCableConnectionType(ForgeDirection side) {
            return AECableType.NONE;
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
    }

    public static final class Drive extends TileDrive implements WirelessDevice {

        private final WirelessAEState wireless = new WirelessAEState(this);

        public Drive() {
            getProxy().setValidSides(java.util.EnumSet.noneOf(ForgeDirection.class));
        }

        @Override
        public WirelessAEState wirelessState() {
            return wireless;
        }

        @Override
        protected ItemStack getItemFromTile(Object obj) {
            return WirelessAEType.DRIVE.stack();
        }

        @Override
        public AECableType getCableConnectionType(ForgeDirection side) {
            return AECableType.NONE;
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
    }

    public static final class Chest extends TileChest implements WirelessDevice {

        private final WirelessAEState wireless = new WirelessAEState(this);

        public Chest() {
            getProxy().setValidSides(java.util.EnumSet.noneOf(ForgeDirection.class));
        }

        @Override
        public WirelessAEState wirelessState() {
            return wireless;
        }

        @Override
        protected ItemStack getItemFromTile(Object obj) {
            return WirelessAEType.CHEST.stack();
        }

        @Override
        public AECableType getCableConnectionType(ForgeDirection side) {
            return AECableType.NONE;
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
    }
}
