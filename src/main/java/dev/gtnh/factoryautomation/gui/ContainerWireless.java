package dev.gtnh.factoryautomation.gui;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.tileentity.TileEntity;

import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.ae.wireless.TileNetworkAccessPoint;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessEnergyReceiver;
import dev.gtnh.factoryautomation.ae.wireless.WirelessBinding;
import dev.gtnh.factoryautomation.ae.wireless.WirelessChannels;
import dev.gtnh.factoryautomation.ae.wireless.WirelessNetworkData;
import dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime;
import dev.gtnh.factoryautomation.network.WirelessRequest;
import dev.gtnh.factoryautomation.network.WirelessSnapshot;
import dev.gtnh.factoryautomation.vacuum.VacuumChannelSelector;
import dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding;

public final class ContainerWireless extends Container {

    private final EntityPlayerMP owner;
    private final TileEntity tile;
    private final WirelessBinding binding;
    private final WirelessVacuumBinding vacuum;
    private final VacuumChannelSelector vacuumSelector;
    private List<NetworkDirectory.Entry> catalogEntries;

    public ContainerWireless() {
        this(null, null);
    }

    public ContainerWireless(EntityPlayerMP owner, TileEntity tile) {
        this.owner = owner;
        this.tile = tile;
        binding = WirelessRuntime.binding(tile);
        vacuum = WirelessVacuumBinding.of(tile);
        vacuumSelector = vacuum == null ? null : new VacuumChannelSelector(vacuum);
    }

    public static boolean mayConfigure(EntityPlayer player, TileEntity tile) {
        if (!WirelessRuntime.loaded(tile) || player.worldObj != tile.getWorldObj()
            || player.getDistanceSq(tile.xCoord + 0.5, tile.yCoord + 0.5, tile.zCoord + 0.5) > 64) return false;
        if (WirelessVacuumBinding.of(tile) != null) return WirelessVacuumBinding.mayConfigure(tile, player);
        return WirelessRuntime.mayConfigure(tile, player);
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return owner == null || player == owner && mayConfigure(player, tile)
            && binding == WirelessRuntime.binding(tile)
            && vacuum == WirelessVacuumBinding.of(tile);
    }

    public WirelessSnapshot handle(WirelessRequest request) {
        if (owner == null || request.window != windowId || !canInteractWith(owner)) return null;
        if (vacuumSelector != null) return vacuumSelector.handle(owner, request);
        if (request.action == WirelessRequest.RETURN_HATCH && binding != null) {
            binding.endpoint()
                .openGui(owner);
            return null;
        }
        WirelessNetworkData data = WirelessNetworkData.get();
        String error = "";
        if (request.action == WirelessRequest.BIND && binding != null) {
            UUID id = NetworkDirectory.parseId(request.network);
            NetworkDirectory.Entry entry = data.directory()
                .get(id);
            if (entry == null || !WirelessRuntime.visible(entry, owner)) error = "denied";
            else if (!binding.bind(id, owner)) error = "denied";
        } else if (request.action == WirelessRequest.UNBIND && binding != null) {
            if (!binding.bind(null, owner)) error = "denied";
        } else if (request.action == WirelessRequest.JOIN && tile instanceof TileNetworkAccessPoint access) {
            UUID id = NetworkDirectory.parseId(request.network);
            error = access.mayJoin(id, owner);
            if (error.isEmpty() && !id.equals(access.network()) && !access.restore(id, owner)) error = "denied";
        } else if (request.action == WirelessRequest.RENAME && tile instanceof TileNetworkAccessPoint access) {
            if (!WirelessRuntime.visible(
                data.directory()
                    .get(access.network()),
                owner)) error = "denied";
            else if (data.directory()
                .rename(access.network(), request.number, request.name)) {
                    data.markDirty();
                } else error = "number_conflict";
        } else if (request.action == WirelessRequest.DELETE) {
            UUID id = NetworkDirectory.parseId(request.network);
            NetworkDirectory.Entry entry = data.directory()
                .get(id);
            if (!WirelessRuntime.visible(entry, owner)) error = "denied";
            else if (WirelessRuntime.pointCount(id) != 0 || !WirelessRuntime.accesses(id)
                .isEmpty()) error = "network_in_use";
            else if (data.directory()
                .delete(id)) data.markDirty();
            else error = "denied";
        } else if (!WirelessRequest.lists(request.action)) error = "denied";
        return snapshot(request, error);
    }

    private WirelessSnapshot snapshot(WirelessRequest request, String error) {
        WirelessSnapshot result = new WirelessSnapshot();
        result.window = windowId;
        result.accessPoint = tile instanceof TileNetworkAccessPoint;
        if (tile instanceof TileWirelessEnergyReceiver receiver) {
            result.energyReceiver = true;
            result.transferRate = receiver.transferRate();
        }
        UUID id = binding == null ? ((TileNetworkAccessPoint) tile).network() : binding.network();
        NetworkDirectory.Entry current = WirelessNetworkData.get()
            .directory()
            .get(id);
        result.network = id == null ? "" : id.toString();
        result.number = current == null ? 0 : current.number;
        result.name = current == null ? "" : current.name;
        result.status = binding == null ? ((TileNetworkAccessPoint) tile).status() : binding.status();
        result.accessPoints = id == null ? 0 : WirelessRuntime.pointCount(id);
        result.loadedPoints = WirelessRuntime.accesses(id)
            .size();
        WirelessChannels channels = new WirelessChannels();
        WirelessChannels.Usage usage = tile instanceof TileNetworkAccessPoint point ? channels.usage(
            java.util.Collections.singletonList(
                point.getProxy()
                    .getNode()))
            : WirelessRuntime.channelUsage(id, channels);
        result.usedChannels = usage.used;
        result.totalChannels = usage.total;
        result.error = error;
        result.search = NetworkDirectory.cleanName(request.search);
        result.catalog = request.action == WirelessRequest.CATALOG;
        if (result.catalog && (request.page == 0 || catalogEntries == null)) {
            // Keep stable page boundaries during one refresh. Permissions are rechecked before each row is sent.
            catalogEntries = tile instanceof TileNetworkAccessPoint point
                ? WirelessRuntime.visibleEntries(point, owner, "")
                : WirelessRuntime.visibleEntries(owner, "");
        }
        List<NetworkDirectory.Entry> entries = result.catalog ? catalogEntries
            : tile instanceof TileNetworkAccessPoint point ? WirelessRuntime.visibleEntries(point, owner, result.search)
                : WirelessRuntime.visibleEntries(owner, result.search);
        result.total = entries.size();
        int pageSize = result.catalog ? WirelessSnapshot.CATALOG_PAGE_SIZE : WirelessSnapshot.PAGE_SIZE;
        int lastPage = Math.max(0, (entries.size() - 1) / pageSize);
        result.page = Math.max(0, Math.min(request.page, lastPage));
        int start = result.page * pageSize;
        for (int i = start; i < Math.min(start + pageSize, entries.size()); i++) {
            NetworkDirectory.Entry entry = entries.get(i);
            if (result.catalog) {
                entry = WirelessNetworkData.get()
                    .directory()
                    .get(entry.id);
                boolean visible = tile instanceof TileNetworkAccessPoint point
                    ? WirelessRuntime.visible(point, owner, entry)
                    : WirelessRuntime.visible(entry, owner);
                if (!visible) continue;
            }
            int points = WirelessRuntime.pointCount(entry.id);
            int loaded = WirelessRuntime.accesses(entry.id)
                .size();
            WirelessChannels.Usage rowUsage = WirelessRuntime.channelUsage(entry.id, channels);
            result.rows.add(
                new WirelessSnapshot.Row(
                    entry.number,
                    entry.name,
                    entry.id.toString(),
                    WirelessRuntime.networkStatus(entry.id),
                    points,
                    loaded,
                    points == 0 && loaded == 0,
                    tile instanceof TileNetworkAccessPoint access
                        && !Objects.equals(
                            access.network(),
                            WirelessNetworkData.get()
                                .directory()
                                .resolve(entry.id))
                        && access.mayJoin(entry.id, owner)
                            .isEmpty(),
                    rowUsage.used,
                    rowUsage.total));
        }
        return result;
    }
}
