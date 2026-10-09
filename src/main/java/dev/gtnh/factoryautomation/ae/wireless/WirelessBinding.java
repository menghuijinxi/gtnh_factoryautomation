package dev.gtnh.factoryautomation.ae.wireless;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.core.worlddata.WorldData;
import gregtech.api.metatileentity.MetaTileEntity;

public final class WirelessBinding {

    private final MetaTileEntity hatch;
    private UUID network;
    private UUID world;
    private UUID boundBy;
    private int playerId;
    private IGridConnection connection;
    private IGridNode source;
    private IGridNode target;
    private String status = "unbound";

    public WirelessBinding(MetaTileEntity hatch) {
        this.hatch = hatch;
    }

    public MetaTileEntity hatch() {
        return hatch;
    }

    public UUID network() {
        return network;
    }

    public UUID world() {
        return world;
    }

    public String status() {
        return status;
    }

    public void bind(UUID id, EntityPlayer player) {
        disconnect();
        network = id;
        world = id == null ? null
            : WirelessNetworkData.get()
                .worldId();
        boundBy = id == null ? null : player.getUniqueID();
        if (id != null) {
            playerId = WorldData.instance()
                .playerData()
                .getPlayerID(player.getGameProfile());
            hatch.getProxy()
                .onReady();
            hatch.getProxy()
                .getNode()
                .setPlayerID(playerId);
        }
        hatch.getBaseMetaTileEntity()
            .markDirty();
        status = id == null ? "unbound" : "offline";
    }

    public void tick() {
        if (network == null) {
            disconnect();
            status = "unbound";
            return;
        }
        WirelessNetworkData data = WirelessNetworkData.get();
        if (!data.worldId()
            .equals(world)
            || data.directory()
                .get(network) == null) {
            disconnect();
            status = "missing";
            return;
        }
        if (boundBy == null || !boundBy.equals(
            hatch.getBaseMetaTileEntity()
                .getOwnerUuid())) {
            disconnect();
            status = "denied";
            return;
        }
        TileNetworkAccessPoint access = WirelessRuntime.access(network);
        IGridNode currentSource = hatch.getProxy()
            .getNode();
        IGridNode currentTarget = access == null ? null
            : access.getProxy()
                .getNode();
        if (currentSource == null || currentTarget == null) {
            disconnect();
            status = "offline";
            return;
        }
        if (currentSource.getPlayerID() != playerId) currentSource.setPlayerID(playerId);
        if (!WirelessRuntime.permitted(access, currentSource.getPlayerID())) {
            disconnect();
            status = "denied";
            return;
        }
        if (source != currentSource || target != currentTarget || !hasConnection(currentSource)) {
            disconnect();
            try {
                connection = appeng.api.AEApi.instance()
                    .createGridConnection(currentSource, currentTarget);
                source = currentSource;
                target = currentTarget;
            } catch (appeng.api.exceptions.FailedConnection ignored) {
                status = "denied";
                return;
            }
        }
        status = currentSource.isActive() ? "online" : "inactive";
    }

    private boolean hasConnection(IGridNode node) {
        if (connection == null) return false;
        for (IGridConnection current : node.getConnections()) if (current == connection) return true;
        return false;
    }

    public void disconnect() {
        if (connection != null && source != null && hasConnection(source)) connection.destroy();
        connection = null;
        source = null;
        target = null;
    }

    public void save(NBTTagCompound tag) {
        tag.removeTag("factoryWireless");
        if (network == null || world == null) return;
        NBTTagCompound saved = new NBTTagCompound();
        saved.setString("network", network.toString());
        saved.setString("world", world.toString());
        if (boundBy != null) saved.setString("boundBy", boundBy.toString());
        saved.setInteger("playerId", playerId);
        tag.setTag("factoryWireless", saved);
    }

    public void load(NBTTagCompound tag) {
        disconnect();
        NBTTagCompound saved = tag.getCompoundTag("factoryWireless");
        network = NetworkDirectory.parseId(saved.getString("network"));
        world = NetworkDirectory.parseId(saved.getString("world"));
        boundBy = NetworkDirectory.parseId(saved.getString("boundBy"));
        playerId = saved.getInteger("playerId");
        status = network == null ? "unbound" : "offline";
    }
}
