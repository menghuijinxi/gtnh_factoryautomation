package dev.gtnh.factoryautomation.ae.diagnostic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.config.AccessRestriction;
import appeng.api.config.SecurityPermissions;
import appeng.api.config.Settings;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.util.DimensionalCoord;
import appeng.me.helpers.IGridProxyable;
import appeng.parts.misc.PartStorageBus;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessBus;
import dev.gtnh.factoryautomation.ae.wireless.WirelessDevice;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

/** An on-demand server scan of AE's registered nodes, never a scan of surrounding chunks. */
public final class StorageDiagnostics {

    public static final int MAX_GRIDS = 256;
    public static final int MAX_BUSES = 16384;
    public static final int MAX_ROWS = 1024;
    public static final int MAX_GROUPS = 128;
    public static final int MAX_GROUP_MEMBERS = 4096;
    public static final int PAGE_SIZE = 5;

    public static final class Report {

        public final List<NBTTagCompound> rows = new ArrayList<>();
        public int grids;
        public int buses;
        public int groups;
        public int skipped;
        public boolean limited;
        public String error = "";
        private final Set<IGrid> authorized = Collections.newSetFromMap(new IdentityHashMap<>());

        public boolean mayView(EntityPlayer player) {
            for (IGrid grid : authorized) if (!permitted(grid, player)) return false;
            return true;
        }
    }

    public static Set<IGrid> roots(TileEntity tile) {
        Set<IGrid> grids = Collections.newSetFromMap(new IdentityHashMap<>());
        if (tile instanceof IGregTechTileEntity gt && gt.getMetaTileEntity() instanceof MTEMultiBlockBase machine) {
            for (Object bus : machine.mInputBusses) proxyGrid(bus, grids);
            for (Object hatch : machine.mInputHatches) proxyGrid(hatch, grids);
        }
        if (tile instanceof IGregTechTileEntity gt) proxyGrid(gt.getMetaTileEntity(), grids);
        if (tile instanceof WirelessDevice device) {
            if (device.wirelessState()
                .proxy() != null)
                nodeGrid(
                    device.wirelessState()
                        .proxy()
                        .getNode(),
                    grids);
        }
        proxyGrid(tile, grids);
        if (tile instanceof IPartHost host) {
            for (ForgeDirection side : ForgeDirection.values()) {
                IPart part = host.getPart(side);
                if (part != null) nodeGrid(part.getGridNode(), grids);
            }
        }
        if (tile instanceof IGridHost host) {
            for (ForgeDirection side : ForgeDirection.values()) nodeGrid(host.getGridNode(side), grids);
        }
        return grids;
    }

    private static void proxyGrid(Object object, Set<IGrid> grids) {
        if (object instanceof IGridProxyable proxy && proxy.getProxy() != null) nodeGrid(
            proxy.getProxy()
                .getNode(),
            grids);
    }

    private static void nodeGrid(IGridNode node, Set<IGrid> grids) {
        if (node != null && node.getGrid() != null) grids.add(node.getGrid());
    }

    public static boolean permitted(IGrid grid, EntityPlayer player) {
        ISecurityGrid security = grid.getCache(ISecurityGrid.class);
        return security != null && security.hasPermission(player, SecurityPermissions.BUILD);
    }

    public static Report scan(TileEntity tile, EntityPlayer player) {
        Report report = new Report();
        Set<IGrid> roots = roots(tile);
        if (roots.isEmpty()) {
            report.error = "no_network";
            return report;
        }
        for (IGrid root : roots) {
            if (!permitted(root, player)) {
                report.error = "permission";
                return report;
            }
            report.authorized.add(root);
        }
        Map<String, NBTTagCompound> locations = new LinkedHashMap<>();
        List<StorageTopology.Edge> edges = new ArrayList<>();
        Set<IGrid> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<IGrid> pending = new ArrayDeque<>(roots);
        while (!pending.isEmpty() && !report.limited) {
            IGrid grid = pending.removeFirst();
            if (!seen.add(grid)) continue;
            if (seen.size() > MAX_GRIDS) {
                report.limited = true;
                break;
            }
            if (!permitted(grid, player)) {
                report.skipped++;
                continue;
            }
            report.grids++;
            report.authorized.add(grid);
            // Machine classes include subclasses such as AE2FC's fluid bus, and wireless hosts register native parts.
            for (Class<? extends IGridHost> type : grid.getMachinesClasses()) {
                if (!PartStorageBus.class.isAssignableFrom(type)) continue;
                for (IGridNode node : grid.getMachines(type)) {
                    if (++report.buses > MAX_BUSES) {
                        report.limited = true;
                        break;
                    }
                    if (!(node.getMachine() instanceof PartStorageBus bus)) continue;
                    if (!node.isActive()) {
                        report.skipped++;
                        continue;
                    }
                    if (!((AccessRestriction) bus.getConfigManager()
                        .getSetting(Settings.ACCESS)).hasPermission(AccessRestriction.READ)) continue;
                    try {
                        TileEntity host = bus.getHost()
                            .getTile();
                        ForgeDirection side = bus.getSide();
                        World world = host.getWorldObj();
                        int x = host.xCoord + side.offsetX;
                        int y = host.yCoord + side.offsetY;
                        int z = host.zCoord + side.offsetZ;
                        if (!world.blockExists(x, y, z)) {
                            report.skipped++;
                            continue;
                        }
                        if (world.getTileEntity(x, y, z) == null) continue;
                        // An attached tile is not necessarily a readable inventory. Use the actual native handler.
                        appeng.me.storage.MEInventoryHandler<?> handler = bus.getInternalHandler();
                        if (handler == null || !handler.getAccess()
                            .hasPermission(AccessRestriction.READ)) continue;
                        String channel = ":" + bus.getStackType()
                            .getId();
                        String id = coordKey(new DimensionalCoord(host)) + ":" + side.ordinal();
                        IGrid target = bus.getConnectedGrid();
                        if (target != null && !permitted(target, player)) {
                            report.skipped++;
                            continue;
                        }
                        String targetKey = target == null ? world.provider.dimensionId + ":" + x + ":" + y + ":" + z
                            : target.getId()
                                .toString();
                        edges.add(
                            new StorageTopology.Edge(id, grid.getId() + channel, targetKey + channel, target != null));
                        NBTTagCompound location = location(
                            host.xCoord,
                            host.yCoord,
                            host.zCoord,
                            world.provider.dimensionId);
                        location.setInteger("side", side.ordinal());
                        location.setInteger("targetX", x);
                        location.setInteger("targetY", y);
                        location.setInteger("targetZ", z);
                        location.setBoolean("wireless", host instanceof TileWirelessBus);
                        location.setBoolean(
                            "fluid",
                            bus.getStackType()
                                .getId()
                                .equals(appeng.util.item.AEFluidStackType.FLUID_STACK_ID));
                        locations.put(id, location);
                        if (target != null && !seen.contains(target)) pending.addLast(target);
                    } catch (RuntimeException e) {
                        report.skipped++;
                        FactoryAutomation.LOG.warn("Unable to inspect an AE storage bus", e);
                    }
                }
                if (report.limited) break;
            }
        }
        Set<String> channels = new LinkedHashSet<>();
        for (StorageTopology.Edge edge : edges) {
            // Only the two channels present on installed native bus parts are examined.
            for (IGrid root : roots) {
                String prefix = root.getId()
                    .toString();
                if (edge.from.startsWith(prefix)) channels.add(edge.from);
            }
        }
        Set<String> reported = new LinkedHashSet<>();
        int groupMembers = 0;
        for (String root : channels) {
            for (StorageTopology.Finding finding : StorageTopology.analyze(root, edges, MAX_GROUPS + 1)) {
                List<String> ids = new ArrayList<>();
                for (StorageTopology.Edge edge : finding.buses) ids.add(edge.id);
                Collections.sort(ids);
                if (!reported.add(finding.reason + ids)) continue;
                if (report.groups >= MAX_GROUPS || report.rows.size() + finding.buses.size() > MAX_ROWS
                    || groupMembers + finding.buses.size() > MAX_GROUP_MEMBERS) {
                    report.limited = true;
                    break;
                }
                groupMembers += finding.buses.size();
                int group = ++report.groups;
                NBTTagList members = new NBTTagList();
                for (StorageTopology.Edge edge : finding.buses) members.appendTag(
                    locations.get(edge.id)
                        .copy());
                for (StorageTopology.Edge edge : finding.buses) {
                    NBTTagCompound row = (NBTTagCompound) locations.get(edge.id)
                        .copy();
                    row.setInteger("group", group);
                    row.setString("reason", finding.reason);
                    // Group members are immutable after analysis; share them across report rows.
                    row.setTag("members", members);
                    report.rows.add(row);
                }
            }
        }
        return report;
    }

    public static NBTTagCompound location(int x, int y, int z, int dimension) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("x", x);
        tag.setInteger("y", y);
        tag.setInteger("z", z);
        tag.setInteger("dim", dimension);
        return tag;
    }

    private static String coordKey(DimensionalCoord coord) {
        return coord.getDimension() + ":" + coord.x + ":" + coord.y + ":" + coord.z;
    }

    private StorageDiagnostics() {}
}
