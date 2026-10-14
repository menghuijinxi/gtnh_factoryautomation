package dev.gtnh.factoryautomation.ae.wireless;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

import appeng.me.helpers.AENetworkProxy;
import appeng.me.helpers.IGridProxyable;
import appeng.tile.AEBaseTile;
import appeng.util.SettingsFrom;

/** Ownership and binding only. Inventories, patterns and upgrades are saved by the native device. */
public final class WirelessAEState implements WirelessEndpoint {

    private static final String OWNER = "factoryWirelessOwner";
    private final AEBaseTile tile;
    private final WirelessBinding binding = new WirelessBinding(this);
    private UUID owner;

    public WirelessAEState(AEBaseTile tile) {
        this.tile = tile;
    }

    public WirelessBinding binding() {
        return binding;
    }

    @Override
    public TileEntity tile() {
        return tile;
    }

    @Override
    public AENetworkProxy proxy() {
        return tile instanceof TileWirelessBus bus ? bus.partProxy() : ((IGridProxyable) tile).getProxy();
    }

    @Override
    public UUID owner() {
        return owner;
    }

    @Override
    public boolean loaded() {
        return WirelessRuntime.loaded(tile);
    }

    @Override
    public boolean energyOnly() {
        return tile instanceof TileWirelessEnergyReceiver;
    }

    @Override
    public void openGui(EntityPlayer player) {
        if (tile.getBlockType() instanceof BlockWirelessDevice block) block.openNativeGui(player, tile);
    }

    public void ready() {
        if (!tile.getWorldObj().isRemote) WirelessRuntime.register(binding);
    }

    public void placed(ItemStack stack, EntityPlayer player) {
        owner = player.getUniqueID();
        NBTTagCompound tag = stack.getTagCompound();
        binding.load(new NBTTagCompound());
        AENetworkProxy proxy = proxy();
        if (proxy != null) proxy.setOwner(player);
        if (tag != null) {
            NBTTagCompound saved = tag.getCompoundTag("factoryWireless");
            if (WirelessNetworkData.get()
                .worldId()
                .equals(NetworkDirectory.parseId(saved.getString("world"))))
                binding.bind(NetworkDirectory.parseId(saved.getString("network")), player);
        }
        tile.markDirty();
    }

    public void read(NBTTagCompound tag) {
        owner = NetworkDirectory.parseId(tag.getString(OWNER));
        binding.load(tag);
    }

    public void write(NBTTagCompound tag) {
        if (owner != null) tag.setString(OWNER, owner.toString());
        binding.save(tag);
    }

    public NBTTagCompound settings(NBTTagCompound tag, SettingsFrom from) {
        if (tag == null) tag = new NBTTagCompound();
        write(tag);
        if (from == SettingsFrom.DISMANTLE_ITEM) tag.removeTag("factoryWireless");
        return tag;
    }
}
