package dev.gtnh.factoryautomation.ae.wireless;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.core.worlddata.WorldData;

public final class WirelessBinding {

    private final WirelessEndpoint endpoint;
    private UUID network;
    private UUID world;
    private UUID boundBy;
    private int playerId;
    private IGridConnection connection;
    private IGridNode source;
    private IGridNode target;
    private TileNetworkAccessPoint targetPoint;
    private IGrid energyGrid;
    private final Map<TileNetworkAccessPoint, Long> failedPoints = new IdentityHashMap<>();
    private long retryAt;
    private String status = "unbound";

    public WirelessBinding(WirelessEndpoint endpoint) {
        this.endpoint = endpoint;
    }

    public WirelessEndpoint endpoint() {
        return endpoint;
    }

    public UUID network() {
        return network;
    }

    public UUID world() {
        return world;
    }

    public String status() {
        if (endpoint != null && endpoint.energyOnly() && targetPoint != null) energySource();
        return status;
    }

    public boolean bind(UUID id, EntityPlayer player) {
        if (endpoint.proxy() != null) endpoint.proxy()
            .onReady();
        if (!WirelessRuntime.mayConfigure(endpoint.tile(), player)) return false;
        if (id != null) {
            id = WirelessNetworkData.get()
                .directory()
                .resolve(id);
            if (id == null) return false;
        }
        if (id != null && !WirelessRuntime.visible(
            WirelessNetworkData.get()
                .directory()
                .get(id),
            player)) return false;
        disconnect();
        if (endpoint.tile() instanceof TileWirelessEnergyReceiver receiver) receiver.resetMeter();
        failedPoints.clear();
        retryAt = 0;
        network = id;
        world = id == null ? null
            : WirelessNetworkData.get()
                .worldId();
        boundBy = id == null ? null : player.getUniqueID();
        if (id != null) {
            playerId = WorldData.instance()
                .playerData()
                .getPlayerID(player.getGameProfile());
            if (endpoint.proxy() != null) {
                endpoint.proxy()
                    .onReady();
                if (endpoint.proxy()
                    .getNode() != null)
                    endpoint.proxy()
                        .getNode()
                        .setPlayerID(playerId);
            }
        }
        endpoint.tile()
            .markDirty();
        status = id == null ? "unbound" : "offline";
        return true;
    }

    /** Updating only the identity preserves a live AE connection, inventories and the original binder's permissions. */
    void migrate(UUID previous, UUID replacement, TileNetworkAccessPoint moved, boolean all) {
        if (!previous.equals(network) || !WirelessNetworkData.get()
            .worldId()
            .equals(world) || !all && targetPoint != moved) return;
        network = replacement;
        failedPoints.clear();
        retryAt = 0;
        endpoint.tile()
            .markDirty();
    }

    private void resolveMigration(WirelessNetworkData data) {
        if (!data.worldId()
            .equals(world)) return;
        UUID replacement = data.directory()
            .resolve(network);
        if (replacement != null && !replacement.equals(network)) migrate(network, replacement, null, true);
    }

    public void tick(WirelessChannels channels, long now) {
        if (network == null) {
            disconnect();
            status = "unbound";
            return;
        }
        WirelessNetworkData data = WirelessNetworkData.get();
        resolveMigration(data);
        if (!data.worldId()
            .equals(world)
            || data.directory()
                .resolve(network) == null) {
            disconnect();
            status = "missing";
            return;
        }
        if (boundBy == null) {
            disconnect();
            status = "denied";
            return;
        }
        IGridNode currentSource = endpoint.proxy() == null ? null
            : endpoint.proxy()
                .getNode();
        if (currentSource == null) {
            disconnect();
            status = "offline";
            return;
        }
        if (currentSource.getPlayerID() != playerId) currentSource.setPlayerID(playerId);
        if (endpoint.energyOnly()) {
            tickEnergy(currentSource);
            return;
        }
        if (connection != null && (source != currentSource || !hasConnection(currentSource)
            || !WirelessRuntime.loaded(targetPoint)
            || !network.equals(targetPoint.network())
            || target != targetPoint.getProxy()
                .getNode()
            || !WirelessRuntime.compatible(targetPoint)
            || !WirelessRuntime.permitted(targetPoint, playerId))) {
            disconnect();
            retryAt = 0;
        }
        if (connection != null) {
            String gridStatus = channels.status(target);
            if (!"online".equals(gridStatus)) {
                status = gridStatus;
                return;
            }
            if (currentSource.meetsChannelRequirements()) {
                status = currentSource.isActive() ? "online" : "inactive";
                return;
            }
            // Recheck only after AE has settled. A failed assignment is not an invitation to reconnect every tick.
            failedPoints.put(targetPoint, now + 100);
            disconnect();
            retryAt = now + 20;
            status = "no_channels";
            return;
        }
        if (now < retryAt) return;
        failedPoints.entrySet()
            .removeIf(entry -> entry.getValue() <= now || !WirelessRuntime.loaded(entry.getKey()));
        TileNetworkAccessPoint selected = null;
        int available = 0;
        String blocked = "offline";
        for (TileNetworkAccessPoint point : WirelessRuntime.accesses(network)) {
            if (!WirelessRuntime.compatible(point)) {
                if ("offline".equals(blocked)) blocked = "network_mismatch";
                continue;
            }
            if (!WirelessRuntime.permitted(point, playerId)) {
                if ("offline".equals(blocked) || "network_mismatch".equals(blocked)) blocked = "denied";
                continue;
            }
            IGridNode node = point.getProxy()
                .getNode();
            String gridStatus = channels.status(node);
            if (!"online".equals(gridStatus)) {
                blocked = gridStatus;
                continue;
            }
            if (failedPoints.containsKey(point)) {
                blocked = "waiting";
                continue;
            }
            int remaining = channels.available(node);
            if (remaining > available) {
                available = remaining;
                selected = point;
            }
            if (!"waiting".equals(blocked)) blocked = "no_channels";
        }
        if (selected == null) {
            status = blocked;
            return;
        }
        IGridNode selectedNode = selected.getProxy()
            .getNode();
        if (!channels.reserve(selectedNode)) {
            status = "waiting";
            return;
        }
        try {
            connection = appeng.api.AEApi.instance()
                .createGridConnection(currentSource, selectedNode);
            source = currentSource;
            target = selectedNode;
            targetPoint = selected;
            status = "waiting";
        } catch (appeng.api.exceptions.FailedConnection ignored) {
            failedPoints.put(selected, now + 100);
            retryAt = now + 20;
            status = "denied";
        }
    }

    /** Resolved once per scheduler pass. Energy-only bindings neither reserve channels nor create grid connections. */
    private void tickEnergy(IGridNode currentSource) {
        if (energySource() != null && WirelessRuntime.compatible(targetPoint)) return;
        disconnect();
        String blocked = "offline";
        for (TileNetworkAccessPoint point : WirelessRuntime.accesses(network)) {
            if (!WirelessRuntime.compatible(point)) {
                if ("offline".equals(blocked)) blocked = "network_mismatch";
                continue;
            }
            if (!WirelessRuntime.permitted(point, playerId)) {
                blocked = "denied";
                continue;
            }
            IGridNode node = point.getProxy()
                .getNode();
            if (node == null || node.getGrid() == null) continue;
            if (node.getGrid() == currentSource.getGrid()) {
                blocked = "same_network";
                continue;
            }
            source = currentSource;
            target = node;
            targetPoint = point;
            energyGrid = node.getGrid();
            if (energySource() != null) return;
        }
        status = blocked;
    }

    /**
     * Constant-time validation at each draw: no network scans, chunk loading or dependence on child power/ channels.
     */
    public IEnergyGrid energySource() {
        if (!endpoint.energyOnly()) return null;
        if (network == null || !endpoint.loaded()) {
            disconnect();
            status = network == null ? "unbound" : "offline";
            return null;
        }
        String unavailable = null;
        WirelessNetworkData data = WirelessNetworkData.get();
        resolveMigration(data);
        if (!data.worldId()
            .equals(world)
            || data.directory()
                .resolve(network) == null)
            unavailable = "missing";
        else if (boundBy == null) unavailable = "denied";
        else if (targetPoint == null) return null;
        else if (!WirelessRuntime.loaded(targetPoint) || !network.equals(targetPoint.network())
            || endpoint.proxy()
                .getNode() != source
            || source == null
            || targetPoint.getProxy()
                .getNode() != target
            || target == null
            || target.getGrid() != energyGrid) unavailable = "offline";
        else if (source.getGrid() == energyGrid) unavailable = "same_network";
        else if (!WirelessRuntime.permitted(targetPoint, playerId)) unavailable = "denied";
        if (unavailable != null) {
            disconnect();
            status = unavailable;
            return null;
        }
        IEnergyGrid energy = energyGrid.getCache(IEnergyGrid.class);
        if (energy == null) {
            disconnect();
            status = "offline";
            return null;
        }
        // The source's power flag is delayed by AE. Querying its actual storage also permits cold startup.
        status = energy.isNetworkPowered() ? "online" : "no_power";
        return energy;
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
        targetPoint = null;
        energyGrid = null;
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
        failedPoints.clear();
        retryAt = 0;
        NBTTagCompound saved = tag.getCompoundTag("factoryWireless");
        network = NetworkDirectory.parseId(saved.getString("network"));
        world = NetworkDirectory.parseId(saved.getString("world"));
        boundBy = NetworkDirectory.parseId(saved.getString("boundBy"));
        playerId = saved.getInteger("playerId");
        status = network == null ? "unbound" : "offline";
    }
}
