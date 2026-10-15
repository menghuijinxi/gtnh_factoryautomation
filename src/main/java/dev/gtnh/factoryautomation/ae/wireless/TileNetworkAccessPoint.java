package dev.gtnh.factoryautomation.ae.wireless;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.EnumSkyBlock;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.implementations.tiles.IColorableTile;
import appeng.api.networking.GridFlags;
import appeng.api.networking.IGridNode;
import appeng.api.networking.pathing.IPathingGrid;
import appeng.api.util.AECableType;
import appeng.api.util.AEColor;
import appeng.api.util.DimensionalCoord;
import appeng.me.helpers.AENetworkProxy;
import appeng.me.helpers.IGridProxyable;

public final class TileNetworkAccessPoint extends TileEntity implements IGridProxyable, IColorableTile {

    private static final String COLOR_TAG = "factoryAccessColor";
    private static final String ONLINE_TAG = "factoryAccessOnline";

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
    private boolean online;
    private AEColor color = AEColor.Transparent;

    public TileNetworkAccessPoint() {
        proxy.setFlags(GridFlags.DENSE_CAPACITY);
        proxy.setIdlePowerUsage(4);
    }

    public void placed(EntityPlayer player, ItemStack stack) {
        owner = player.getUniqueID();
        proxy.setOwner(player);
        if (stack.hasTagCompound()) {
            readColor(stack.getTagCompound());
            NBTTagCompound tag = stack.getTagCompound()
                .getCompoundTag("factoryWireless");
            WirelessNetworkData data = WirelessNetworkData.get();
            UUID savedNetwork = data.directory()
                .resolve(NetworkDirectory.parseId(tag.getString("network")));
            if (data.worldId()
                .equals(NetworkDirectory.parseId(tag.getString("world")))
                && WirelessRuntime.visible(
                    data.directory()
                        .get(savedNetwork),
                    player)) {
                network = savedNetwork;
                world = NetworkDirectory.parseId(tag.getString("world"));
            }
        }
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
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

    public boolean isOnline() {
        return online;
    }

    private void updateStatus(String next) {
        status = next;
        boolean active = "online".equals(next);
        if (online == active) return;
        online = active;
        if (worldObj != null) {
            worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
            worldObj.updateLightByType(EnumSkyBlock.Block, xCoord, yCoord, zCoord);
        }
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
            if (!data.worldId()
                .equals(world)) network = null;
            proxy.onReady();
            ready = true;
            // Chunk lighting may still contain the previously saved online block's light.
            worldObj.updateLightByType(EnumSkyBlock.Block, xCoord, yCoord, zCoord);
        }
        if (network != null) {
            UUID resolved = WirelessNetworkData.get()
                .directory()
                .resolve(network);
            if (resolved != null && !resolved.equals(network)) {
                WirelessRuntime.remove(this);
                network = resolved;
                markDirty();
            }
        }
        if (network == null) {
            IGridNode node = proxy.getNode();
            boolean connected = node != null && !node.getConnections()
                .isEmpty()
                && !((IPathingGrid) node.getGrid()
                    .getCache(IPathingGrid.class)).isNetworkBooting();
            if (connected && !WirelessRuntime.permitted(this, node.getPlayerID())) {
                updateStatus("denied");
                return;
            }
            WirelessNetworkData data = WirelessNetworkData.get();
            NetworkDirectory.Entry selected = data.directory()
                .automatic(owner, connected, entry -> {
                    for (TileNetworkAccessPoint point : WirelessRuntime.accesses(entry.id)) {
                        if (WirelessRuntime.sameGrid(this, point) && WirelessRuntime.compatible(point)) return true;
                    }
                    return false;
                });
            if (selected == null) {
                updateStatus(
                    node != null && !node.getConnections()
                        .isEmpty() ? "waiting" : "unconnected");
                return;
            }
            network = selected.id;
            world = data.worldId();
            data.markDirty();
            markDirty();
        }
        NetworkDirectory.Entry entry = WirelessNetworkData.get()
            .directory()
            .get(network);
        if (entry == null) {
            WirelessRuntime.remove(this);
            updateStatus("missing");
            return;
        }
        WirelessRuntime.register(this);
        updateStatus(
            !WirelessRuntime.compatible(this) ? "network_mismatch"
                : proxy.getNode() != null && proxy.getNode()
                    .isActive() ? "online" : proxy.isPowered() ? "waiting" : "no_power");
    }

    public String mayJoin(UUID id, EntityPlayer player) {
        NetworkDirectory directory = WirelessNetworkData.get()
            .directory();
        id = directory.resolve(id);
        NetworkDirectory.Entry entry = directory.get(id);
        if (!ready || !WirelessRuntime.permitted(proxy, player) || !WirelessRuntime.visible(entry, player))
            return "denied";
        TileNetworkAccessPoint existing = WirelessRuntime.access(id);
        return existing != null && !WirelessRuntime.sameGrid(existing, this) ? "network_mismatch" : "";
    }

    public boolean restore(UUID id, EntityPlayer player) {
        WirelessNetworkData data = WirelessNetworkData.get();
        if (!mayJoin(id, player).isEmpty()) return false;
        id = data.directory()
            .resolve(id);
        if (id.equals(network)) return true;
        UUID previous = network;
        WirelessRuntime.remove(this);
        network = id;
        world = data.worldId();
        markDirty();
        boolean registered = WirelessRuntime.register(this);
        if (registered) WirelessRuntime.shared(this, previous);
        return registered;
    }

    /** A freshly placed blueprint point has not yet initialized its AE node. Runtime still enforces grid membership. */
    public void restoreBlueprint(UUID id, int savedColor, EntityPlayer player) {
        if (!WirelessRuntime.permitted(proxy, player))
            throw new IllegalArgumentException("factoryautomation.blueprint.permission");
        NetworkDirectory directory = WirelessNetworkData.get()
            .directory();
        if (id != null) {
            id = directory.resolve(id);
            if (id == null) throw new IllegalArgumentException("factoryautomation.blueprint.network");
        }
        NetworkDirectory.Entry entry = directory.get(id);
        if (id != null && !WirelessRuntime.visible(entry, player))
            throw new IllegalArgumentException("factoryautomation.blueprint.network");
        if (ready && id != null && !mayJoin(id, player).isEmpty())
            throw new IllegalArgumentException("factoryautomation.blueprint.network");
        broken();
        owner = player.getUniqueID();
        network = id;
        world = WirelessNetworkData.get()
            .worldId();
        color = savedColor >= 0 && savedColor < AEColor.values().length ? AEColor.values()[savedColor]
            : AEColor.Transparent;
        proxy.setOwner(player);
        proxy.setColor(color);
        if (ready && proxy.getNode() != null) proxy.getNode()
            .updateState();
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
    }

    public ItemStack drop() {
        ItemStack item = new ItemStack(WirelessContent.accessPoint);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger(COLOR_TAG, color.ordinal());
        item.setTagCompound(tag);
        return item;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        status = "offline";
        online = false;
        owner = NetworkDirectory.parseId(tag.getString("owner"));
        network = NetworkDirectory.parseId(tag.getString("network"));
        world = NetworkDirectory.parseId(tag.getString("world"));
        readColor(tag);
        proxy.readFromNBT(tag);
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        if (owner != null) tag.setString("owner", owner.toString());
        if (network != null) tag.setString("network", network.toString());
        if (world != null) tag.setString("world", world.toString());
        tag.setInteger(COLOR_TAG, color.ordinal());
        proxy.writeToNBT(tag);
    }

    private void readColor(NBTTagCompound tag) {
        int value = tag.hasKey(COLOR_TAG, 3) ? tag.getInteger(COLOR_TAG) : AEColor.Transparent.ordinal();
        color = value >= 0 && value < AEColor.values().length ? AEColor.values()[value] : AEColor.Transparent;
        proxy.setColor(color);
    }

    @Override
    public AEColor getColor() {
        return color;
    }

    @Override
    public boolean recolourBlock(ForgeDirection side, AEColor colour, EntityPlayer who) {
        if (colour == null || colour == color
            || worldObj == null
            || worldObj.isRemote
            || who != null && !WirelessRuntime.permitted(proxy, who)) return false;
        color = colour;
        proxy.setColor(color);
        if (ready && proxy.getNode() != null) proxy.getNode()
            .updateState();
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
        return true;
    }

    @Override
    public Packet getDescriptionPacket() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger(COLOR_TAG, color.ordinal());
        tag.setBoolean(ONLINE_TAG, online);
        return new S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 0, tag);
    }

    @Override
    public void onDataPacket(NetworkManager manager, S35PacketUpdateTileEntity packet) {
        NBTTagCompound tag = packet.func_148857_g();
        readColor(tag);
        boolean previous = online;
        online = tag.getBoolean(ONLINE_TAG);
        if (previous != online) worldObj.updateLightByType(EnumSkyBlock.Block, xCoord, yCoord, zCoord);
        worldObj.markBlockRangeForRenderUpdate(xCoord, yCoord, zCoord, xCoord, yCoord, zCoord);
    }

    @Override
    public void invalidate() {
        WirelessRuntime.remove(this);
        proxy.invalidate();
        ready = false;
        status = "offline";
        online = false;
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
        status = "offline";
        online = false;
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
    public void gridChanged() {
        ticks = 19;
    }

    @Override
    public void securityBreak() {
        worldObj.func_147480_a(xCoord, yCoord, zCoord, true);
    }
}
