package dev.gtnh.factoryautomation.ae.wireless;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.gui.ContainerWireless;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

public final class WirelessRuntime {

    private static final Map<UUID, Set<TileNetworkAccessPoint>> accessPoints = new HashMap<>();
    private static final Map<UUID, TileNetworkAccessPoint> anchors = new HashMap<>();
    private static final Map<UUID, IGrid> anchorGrids = new HashMap<>();
    private static final Set<WirelessBinding> hatches = new HashSet<>();
    private long ticks;

    public static boolean loaded(TileEntity tile) {
        if (tile == null || tile.isInvalid()) return false;
        World world = tile.getWorldObj();
        return world != null && !world.isRemote
            && DimensionManager.getWorld(world.provider.dimensionId) == world
            && world.blockExists(tile.xCoord, tile.yCoord, tile.zCoord)
            && world.getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) == tile;
    }

    public static TileNetworkAccessPoint access(UUID id) {
        List<TileNetworkAccessPoint> points = accesses(id);
        TileNetworkAccessPoint anchor = anchors.get(id);
        IGrid grid = anchorGrids.get(id);
        if (grid != null && (anchor == null || anchor.getProxy()
            .getNode() == null
            || anchor.getProxy()
                .getNode()
                .getGrid() != grid)) {
            for (TileNetworkAccessPoint point : points) {
                IGridNode node = point.getProxy()
                    .getNode();
                if (node != null && node.getGrid() == grid) {
                    anchor = point;
                    break;
                }
            }
        }
        if (!points.contains(anchor)) {
            anchor = points.isEmpty() ? null : points.get(0);
        }
        if (anchor == null) {
            anchors.remove(id);
            anchorGrids.remove(id);
        } else {
            anchors.put(id, anchor);
            IGridNode node = anchor.getProxy()
                .getNode();
            if (node != null) anchorGrids.put(id, node.getGrid());
        }
        return anchor;
    }

    public static List<TileNetworkAccessPoint> accesses(UUID id) {
        Set<TileNetworkAccessPoint> points = accessPoints.get(id);
        if (points == null) return new ArrayList<>();
        points.removeIf(point -> !loaded(point));
        if (points.isEmpty()) accessPoints.remove(id);
        return new ArrayList<>(points);
    }

    public static boolean sameGrid(TileNetworkAccessPoint a, TileNetworkAccessPoint b) {
        if (a == null || b == null) return false;
        IGridNode first = a.getProxy()
            .getNode();
        IGridNode second = b.getProxy()
            .getNode();
        return first != null && second != null && first.getGrid() == second.getGrid();
    }

    public static boolean compatible(TileNetworkAccessPoint point) {
        return sameGrid(point, access(point.network()));
    }

    public static boolean register(TileNetworkAccessPoint tile) {
        if (tile.network() == null) return false;
        accessPoints.computeIfAbsent(tile.network(), ignored -> new LinkedHashSet<>())
            .add(tile);
        WirelessNetworkData data = WirelessNetworkData.get();
        if (data.directory()
            .track(tile.network(), tile.location())) data.markDirty();
        return true;
    }

    public static void remove(TileNetworkAccessPoint tile) {
        Set<TileNetworkAccessPoint> points = accessPoints.get(tile.network());
        if (points != null) {
            points.remove(tile);
            if (points.isEmpty()) {
                accessPoints.remove(tile.network());
                anchorGrids.remove(tile.network());
            }
        }
        if (anchors.get(tile.network()) == tile) anchors.remove(tile.network());
    }

    public static void register(WirelessBinding binding) {
        hatches.add(binding);
    }

    public static void shared(TileNetworkAccessPoint point, UUID previous) {
        if (previous == null || previous.equals(point.network())) return;
        WirelessNetworkData data = WirelessNetworkData.get();
        boolean all = pointCount(previous) == 0;
        if (all && data.directory()
            .redirect(previous, point.network())) data.markDirty();
        for (WirelessBinding binding : hatches) {
            if (binding.endpoint()
                .loaded()) binding.migrate(previous, point.network(), point, all);
        }
    }

    public static void clear() {
        WirelessPlacementBinding.clear();
        for (WirelessBinding binding : hatches) binding.disconnect();
        hatches.clear();
        accessPoints.clear();
        anchors.clear();
        anchorGrids.clear();
    }

    public static boolean permitted(TileNetworkAccessPoint access, int playerId) {
        try {
            return access.getProxy()
                .getSecurity()
                .hasPermission(playerId, SecurityPermissions.BUILD);
        } catch (GridAccessException ignored) {
            return false;
        }
    }

    /** Use AE's own default permissions and biometric cards; a placer UUID is not an access policy. */
    public static boolean permitted(AENetworkProxy proxy, EntityPlayer player) {
        if (proxy == null || player == null) return false;
        // Freshly placed, isolated devices have no AE security network yet.
        if (proxy.getNode() == null) return true;
        try {
            return proxy.getSecurity()
                .hasPermission(player, SecurityPermissions.BUILD);
        } catch (GridAccessException ignored) {
            return false;
        }
    }

    public static boolean mayConfigure(TileEntity tile, EntityPlayer player) {
        if (tile instanceof TileNetworkAccessPoint point) return permitted(point.getProxy(), player);
        WirelessBinding binding = binding(tile);
        if (binding == null || !permitted(
            binding.endpoint()
                .proxy(),
            player)) return false;
        // An unpowered/disconnected endpoint must not bypass the security of a loaded source network.
        for (TileNetworkAccessPoint point : accesses(
            WirelessNetworkData.get()
                .directory()
                .resolve(binding.network()))) {
            if (compatible(point)) return permitted(point.getProxy(), player);
        }
        return true;
    }

    public static boolean visible(NetworkDirectory.Entry entry, EntityPlayer player) {
        if (entry == null || player == null) return false;
        UUID id = WirelessNetworkData.get()
            .directory()
            .resolve(entry.id);
        if (id == null) return pointCount(entry.id) == 0;
        boolean loaded = false;
        for (TileNetworkAccessPoint point : accesses(id)) {
            if (!compatible(point)) continue;
            loaded = true;
            if (permitted(point.getProxy(), player)) return true;
        }
        // An unused retained number has no AE network to protect. Unloaded memberships are not unused numbers.
        return !loaded && pointCount(id) == 0;
    }

    /** Prune only coordinates whose chunks are loaded; unloading is never evidence that a block was broken. */
    public static int pointCount(UUID id) {
        WirelessNetworkData data = WirelessNetworkData.get();
        for (NetworkDirectory.Location location : data.directory()
            .locations(id)) {
            World world = DimensionManager.getWorld(location.dimension);
            if (world == null || !world.blockExists(location.x, location.y, location.z)) continue;
            TileEntity tile = world.getTileEntity(location.x, location.y, location.z);
            if (!(tile instanceof TileNetworkAccessPoint point) || !id.equals(point.network())) {
                if (data.directory()
                    .untrack(location)) data.markDirty();
            }
        }
        return data.directory()
            .pointCount(id);
    }

    public static String networkStatus(UUID id) {
        String status = "offline";
        for (TileNetworkAccessPoint point : accesses(id)) {
            if (!compatible(point)) continue;
            status = point.status();
            if ("online".equals(status)) return status;
        }
        return status;
    }

    public static WirelessChannels.Usage channelUsage(UUID id, WirelessChannels channels) {
        List<IGridNode> nodes = new ArrayList<>();
        for (TileNetworkAccessPoint point : accesses(id)) {
            if (compatible(point)) nodes.add(
                point.getProxy()
                    .getNode());
        }
        return channels.usage(nodes);
    }

    public static List<NetworkDirectory.Entry> visibleEntries(EntityPlayer player, String search) {
        List<NetworkDirectory.Entry> entries = new ArrayList<>();
        for (NetworkDirectory.Entry entry : WirelessNetworkData.get()
            .directory()
            .entries()) {
            if (visible(entry, player)) entries.add(entry);
        }
        return NetworkDirectory.search(entries, search);
    }

    /** An access point can share only numbers belonging to its physical ME grid, or unused retained numbers. */
    public static List<NetworkDirectory.Entry> visibleEntries(TileNetworkAccessPoint point, EntityPlayer player,
        String search) {
        List<NetworkDirectory.Entry> entries = new ArrayList<>();
        for (NetworkDirectory.Entry entry : WirelessNetworkData.get()
            .directory()
            .entries()) {
            if (visible(point, player, entry)) entries.add(entry);
        }
        return NetworkDirectory.search(entries, search);
    }

    public static boolean visible(TileNetworkAccessPoint point, EntityPlayer player, NetworkDirectory.Entry entry) {
        return visible(entry, player) && (entry.id.equals(point.network()) || point.mayJoin(entry.id, player)
            .isEmpty()
            || WirelessNetworkData.get()
                .directory()
                .resolve(entry.id) == null && pointCount(entry.id) == 0);
    }

    public static WirelessBinding binding(TileEntity tile) {
        if (tile instanceof WirelessDevice device) return device.wirelessState()
            .binding();
        if (!(tile instanceof IGregTechTileEntity)) return null;
        Object meta = ((IGregTechTileEntity) tile).getMetaTileEntity();
        return meta instanceof WirelessHatch ? ((WirelessHatch) meta).wirelessBinding() : null;
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        WirelessPlacementBinding.tick();
        if (++ticks % 20 != 0) return;
        WirelessChannels channels = new WirelessChannels();
        Iterator<WirelessBinding> iterator = hatches.iterator();
        while (iterator.hasNext()) {
            WirelessBinding binding = iterator.next();
            if (!binding.endpoint()
                .loaded()) {
                binding.disconnect();
                iterator.remove();
            } else binding.tick(channels, ticks);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void interact(PlayerInteractEvent event) {
        if (event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK || event.world.isRemote
            || event.entityPlayer == null
            || !event.world.blockExists(event.x, event.y, event.z)) return;
        TileEntity tile = event.world.getTileEntity(event.x, event.y, event.z);
        var vacuum = dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding.of(tile);
        if (vacuum != null) {
            EntityPlayer player = event.entityPlayer;
            if (WirelessMemoryCards.isCard(player.getHeldItem())) {
                event.setCanceled(true);
                dev.gtnh.factoryautomation.vacuum.VacuumMemoryCards.interact(player, vacuum);
            } else if (player.isSneaking() && player.getHeldItem() == null
                && player instanceof net.minecraft.entity.player.EntityPlayerMP serverPlayer
                && ContainerWireless.mayConfigure(player, tile)) {
                    event.setCanceled(true);
                    dev.gtnh.factoryautomation.network.WirelessNetwork.openSelector(serverPlayer, tile);
                }
            return;
        }
        WirelessBinding binding = binding(tile);
        if (!(tile instanceof TileNetworkAccessPoint) && binding == null) return;
        EntityPlayer player = event.entityPlayer;
        if (WirelessMemoryCards.isCard(player.getHeldItem())) {
            event.setCanceled(true);
            WirelessMemoryCards.interact(player, tile, binding);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void placed(BlockEvent.PlaceEvent event) {
        WirelessPlacementBinding.placed(event);
    }

    @SubscribeEvent
    public void refreshCards(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && !event.player.worldObj.isRemote
            && event.player.ticksExisted % 20 == 0) {
            WirelessMemoryCards.refreshInventory(event.player);
            dev.gtnh.factoryautomation.vacuum.VacuumMemoryCards.refreshInventory(event.player);
        }
    }
}
