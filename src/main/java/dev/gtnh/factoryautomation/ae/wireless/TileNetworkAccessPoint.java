package dev.gtnh.factoryautomation.ae.wireless;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.networking.GridFlags;
import appeng.api.networking.IGridNode;
import appeng.api.util.AECableType;
import appeng.api.util.DimensionalCoord;
import appeng.me.helpers.AENetworkProxy;
import appeng.me.helpers.IGridProxyable;

public final class TileNetworkAccessPoint extends TileEntity implements IGridProxyable {

    private final AENetworkProxy proxy = new AENetworkProxy(
        this,
        "proxy",
        new ItemStack(WirelessContent.accessPoint),
        true);
    private UUID network;
    private UUID world;
    private UUID owner;
    private boolean ready;
    private int ticks;
    private String status = "offline";

    public TileNetworkAccessPoint() {
        proxy.setFlags(GridFlags.DENSE_CAPACITY);
        proxy.setIdlePowerUsage(4);
    }

    public void placed(EntityPlayer player, ItemStack stack) {
        owner = player.getUniqueID();
        proxy.setOwner(player);
        if (stack.hasTagCompound()) {
            NBTTagCompound tag = stack.getTagCompound()
                .getCompoundTag("factoryWireless");
            UUID itemOwner = NetworkDirectory.parseId(tag.getString("owner"));
            if (owner.equals(itemOwner)) {
                network = NetworkDirectory.parseId(tag.getString("network"));
                world = NetworkDirectory.parseId(tag.getString("world"));
            }
        }
        markDirty();
    }

    public UUID network() {
        return network;
    }

    public UUID owner() {
        return owner;
    }

    public String status() {
        return status;
    }

    public NetworkDirectory.Location location() {
        return new NetworkDirectory.Location(worldObj.provider.dimensionId, xCoord, yCoord, zCoord);
    }

    public void broken() {
        WirelessRuntime.remove(this);
        WirelessNetworkData data = WirelessNetworkData.get();
        if (data.directory()
            .untrack(location())) data.markDirty();
    }

    @Override
    public void updateEntity() {
        if (worldObj.isRemote || owner == null) return;
        if (ready && ++ticks % 20 != 0) return;
        if (!ready) {
            WirelessNetworkData data = WirelessNetworkData.get();
            NetworkDirectory.Entry entry = data.directory()
                .get(network);
            if (network == null || !data.worldId()
                .equals(world)) {
                entry = data.directory()
                    .create(owner);
                network = entry.id;
                world = data.worldId();
                data.markDirty();
                markDirty();
            }
            proxy.onReady();
            ready = true;
        }
        NetworkDirectory.Entry entry = WirelessNetworkData.get()
            .directory()
            .get(network);
        if (entry == null || !entry.owner.equals(owner)) {
            WirelessRuntime.remove(this);
            status = entry == null ? "missing" : "denied";
            return;
        }
        WirelessRuntime.register(this);
        status = !WirelessRuntime.compatible(this) ? "network_mismatch"
            : proxy.getNode() != null && proxy.getNode()
                .isActive() ? "online" : proxy.isPowered() ? "waiting" : "no_power";
    }

    public String mayJoin(UUID id, EntityPlayer player) {
        NetworkDirectory.Entry entry = WirelessNetworkData.get()
            .directory()
            .get(id);
        if (!ready || !player.getUniqueID()
            .equals(owner) || entry == null || !owner.equals(entry.owner)) return "denied";
        TileNetworkAccessPoint existing = WirelessRuntime.access(id);
        return existing != null && !WirelessRuntime.sameGrid(existing, this) ? "network_mismatch" : "";
    }

    public boolean restore(UUID id, EntityPlayer player) {
        WirelessNetworkData data = WirelessNetworkData.get();
        if (!mayJoin(id, player).isEmpty()) return false;
        WirelessRuntime.remove(this);
        network = id;
        world = data.worldId();
        markDirty();
        return WirelessRuntime.register(this);
    }

    public ItemStack drop() {
        ItemStack item = new ItemStack(WirelessContent.accessPoint);
        if (network != null && world != null && owner != null) {
            NBTTagCompound tag = new NBTTagCompound();
            NBTTagCompound saved = new NBTTagCompound();
            saved.setString("network", network.toString());
            saved.setString("world", world.toString());
            saved.setString("owner", owner.toString());
            tag.setTag("factoryWireless", saved);
            item.setTagCompound(tag);
        }
        return item;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        owner = NetworkDirectory.parseId(tag.getString("owner"));
        network = NetworkDirectory.parseId(tag.getString("network"));
        world = NetworkDirectory.parseId(tag.getString("world"));
        proxy.readFromNBT(tag);
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        if (owner != null) tag.setString("owner", owner.toString());
        if (network != null) tag.setString("network", network.toString());
        if (world != null) tag.setString("world", world.toString());
        proxy.writeToNBT(tag);
    }

    @Override
    public void invalidate() {
        WirelessRuntime.remove(this);
        proxy.invalidate();
        ready = false;
        super.invalidate();
    }

    @Override
    public void onChunkUnload() {
        WirelessRuntime.remove(this);
        NBTTagCompound state = new NBTTagCompound();
        proxy.writeToNBT(state);
        proxy.onChunkUnload();
        proxy.readFromNBT(state);
        ready = false;
        super.onChunkUnload();
    }

    @Override
    public AENetworkProxy getProxy() {
        return proxy;
    }

    @Override
    public IGridNode getGridNode(ForgeDirection direction) {
        return proxy.getNode();
    }

    @Override
    public AECableType getCableConnectionType(ForgeDirection direction) {
        return AECableType.DENSE;
    }

    @Override
    public DimensionalCoord getLocation() {
        return new DimensionalCoord(this);
    }

    @Override
    public void gridChanged() {}

    @Override
    public void securityBreak() {
        worldObj.func_147480_a(xCoord, yCoord, zCoord, true);
    }
}
