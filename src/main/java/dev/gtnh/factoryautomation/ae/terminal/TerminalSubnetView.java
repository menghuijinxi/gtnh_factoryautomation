package dev.gtnh.factoryautomation.ae.terminal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.storage.ITerminalHost;
import appeng.parts.misc.PartStorageBus;

/** Discovers AE grids linked by storage buses without loading chunks. */
public final class TerminalSubnetView {

    public static final String ALL = "";
    public static final String LOCAL = "local";
    private static final int MAX_NETWORKS = 64;
    private static final int MAX_BUSES = 4096;

    public static final class Option {

        public final String id;
        public final String kind;
        public final int index;
        public final int dimension;
        public final int x;
        public final int y;
        public final int z;
        public final IGrid grid;

        private Option(String id, String kind, int index, int dimension, int x, int y, int z, IGrid grid) {
            this.id = id;
            this.kind = kind;
            this.index = index;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.grid = grid;
        }
    }

    private TerminalSubnetView() {}

    public static IGrid root(Object host) {
        if (host instanceof IActionHost actionHost) {
            IGridNode node = actionHost.getActionableNode();
            return node == null ? null : node.getGrid();
        }
        return null;
    }

    public static boolean isInventoryPage(Object container) {
        if (!(container instanceof appeng.container.implementations.ContainerMEMonitorable monitorable)) return false;
        if (!(monitorable.getTarget() instanceof ITerminalHost host) || !TerminalAccess.supports(host)) return false;
        return !(container instanceof appeng.container.implementations.ContainerCraftingTerm)
            && !(container instanceof appeng.container.implementations.ContainerPatternTerm)
            && !(container instanceof appeng.container.implementations.ContainerInterfaceTerminal);
    }

    public static List<Option> options(IGrid root, EntityPlayer player) {
        List<Option> result = new ArrayList<>();
        result.add(new Option(ALL, "all", 0, 0, 0, 0, 0, root));
        result.add(new Option(LOCAL, "local", 0, 0, 0, 0, 0, root));
        if (root == null || player == null) return result;

        Set<IGrid> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        seen.add(root);
        Deque<IGrid> pending = new ArrayDeque<>();
        pending.add(root);
        int buses = 0;
        while (!pending.isEmpty() && result.size() - 2 < MAX_NETWORKS && buses < MAX_BUSES) {
            IGrid grid = pending.removeFirst();
            for (PartStorageBus bus : buses(grid)) {
                if (++buses > MAX_BUSES) break;
                IGridNode node = bus.getActionableNode();
                if (node == null || !node.isActive()) continue;
                IGrid connected;
                try {
                    connected = bus.getConnectedGrid();
                } catch (RuntimeException | LinkageError unavailable) {
                    continue;
                }
                if (connected == null || !seen.add(connected) || !canView(connected, player)) continue;
                var tile = bus.getHost().getTile();
                int dimension = tile.getWorldObj() == null ? 0 : tile.getWorldObj().provider.dimensionId;
                int index = result.size() - 1;
                result.add(new Option(
                    "network:" + connected.getId(),
                    "network",
                    index,
                    dimension,
                    tile.xCoord,
                    tile.yCoord,
                    tile.zCoord,
                    connected));
                if (result.size() - 2 < MAX_NETWORKS) pending.addLast(connected);
            }
        }
        return result;
    }

    public static IGrid resolve(IGrid root, EntityPlayer player, String selection) {
        if (root == null || selection == null || selection.isEmpty()) return null;
        for (Option option : options(root, player)) if (selection.equals(option.id)) return option.grid;
        return null;
    }

    private static List<PartStorageBus> buses(IGrid grid) {
        List<PartStorageBus> result = new ArrayList<>();
        for (Class<? extends IGridHost> type : grid.getMachinesClasses()) {
            if (!PartStorageBus.class.isAssignableFrom(type)) continue;
            for (IGridNode node : grid.getMachines(type)) if (node.getMachine() instanceof PartStorageBus bus)
                result.add(bus);
        }
        result.sort((first, second) -> {
            var a = first.getHost().getTile();
            var b = second.getHost().getTile();
            int compared = Integer.compare(a.xCoord, b.xCoord);
            if (compared == 0) compared = Integer.compare(a.yCoord, b.yCoord);
            if (compared == 0) compared = Integer.compare(a.zCoord, b.zCoord);
            if (compared == 0) compared = Integer.compare(first.getSide().ordinal(), second.getSide().ordinal());
            return compared;
        });
        return result;
    }

    public static boolean canView(IGrid grid, EntityPlayer player) {
        ISecurityGrid security = grid.getCache(ISecurityGrid.class);
        return security != null && security.hasPermission(player, SecurityPermissions.EXTRACT);
    }
}
