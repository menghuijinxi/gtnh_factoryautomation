package dev.gtnh.factoryautomation.ae.wireless;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.networking.GridFlags;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridMultiblock;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.pathing.ControllerState;
import appeng.api.networking.pathing.IPathingGrid;
import appeng.me.GridNode;
import appeng.me.pathfinding.IPathItem;

/** Version-pinned adapter: reads finalized AE routes, never modifies AE's channel counters or pathing tree. */
public final class WirelessChannels {

    private static final int MAX_CONNECTIONS_PER_GRID = 8;
    private static final int MAX_ROUTE_NODES = 4096;
    private final Map<IGrid, GridState> grids = new IdentityHashMap<>();
    private final Map<IGridNode, Route> routes = new IdentityHashMap<>();
    private final ChannelBudget budget = new ChannelBudget();
    private final Predicate<IGridNode> controller;

    public WirelessChannels() {
        this(WirelessChannels::isController);
    }

    WirelessChannels(Predicate<IGridNode> controller) {
        this.controller = controller;
    }

    private static boolean isController(IGridNode node) {
        // TileController implements optional RotaryCraft APIs. Avoid linking those APIs in our compile dependencies.
        Object machine = node.getMachine();
        for (Class<?> type = machine == null ? null : machine.getClass(); type != null; type = type.getSuperclass()) {
            if ("appeng.tile.networking.TileController".equals(type.getName())) return true;
        }
        return false;
    }

    public String status(IGridNode node) {
        if (node == null) return "offline";
        GridState grid = grid(node.getGrid());
        return grid.status;
    }

    public int available(IGridNode node) {
        Route route = route(node);
        return "online".equals(route.grid.status) ? budget.available(route.limits) : 0;
    }

    public boolean reserve(IGridNode node) {
        Route route = route(node);
        if (!"online".equals(route.grid.status) || route.grid.connections >= MAX_CONNECTIONS_PER_GRID
            || !budget.reserve(route.limits)) return false;
        route.grid.connections++;
        return true;
    }

    /** Flow through the selected points plus jointly usable headroom; shared trunks are counted once. */
    public Usage usage(List<IGridNode> nodes) {
        Set<IGridNode> selected = Collections.newSetFromMap(new IdentityHashMap<>());
        for (IGridNode node : nodes) if (node != null) selected.add(node);
        Set<IGrid> adHocGrids = Collections.newSetFromMap(new IdentityHashMap<>());
        ChannelBudget capacity = new ChannelBudget();
        long used = 0;
        long free = 0;
        for (IGridNode node : selected) {
            Route route = route(node);
            if (!"online".equals(route.grid.status)) continue;
            int available = capacity.available(route.limits);
            capacity.reserve(route.limits, available);
            free += available;
            boolean count = route.grid.pathing.getControllerState() == ControllerState.NO_CONTROLLER
                ? adHocGrids.add(node.getGrid())
                : route.path.stream()
                    .noneMatch(parent -> parent != node && selected.contains(parent));
            if (count && node instanceof GridNode gridNode) used += gridNode.getUsedChannels();
        }
        return new Usage((int) Math.min(Integer.MAX_VALUE, used), (int) Math.min(Integer.MAX_VALUE, used + free));
    }

    public static final class Usage {

        public final int used;
        public final int total;

        public Usage(int used, int total) {
            this.used = used;
            this.total = total;
        }

        public String format() {
            return used + "/" + (total == Integer.MAX_VALUE ? "∞" : total);
        }
    }

    private GridState grid(IGrid grid) {
        return grids.computeIfAbsent(grid, GridState::new);
    }

    private Route route(IGridNode node) {
        return routes.computeIfAbsent(node, this::inspect);
    }

    private Route inspect(IGridNode start) {
        GridState state = grid(start.getGrid());
        List<ChannelBudget.Limit> limits = new ArrayList<>();
        if (!"online".equals(state.status)) return new Route(state, limits);
        if (start instanceof GridNode node && node.getMaxChannels() == Integer.MAX_VALUE)
            return new Route(state, limits);
        if (state.pathing.getControllerState() == ControllerState.NO_CONTROLLER) {
            if (state.adHoc == null) state.adHoc = new ChannelBudget.Limit(state, 8 - adHocDemand(start.getGrid()));
            limits.add(state.adHoc);
            return new Route(state, limits);
        }
        Set<IGridNode> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        IGridNode current = start;
        while (current instanceof GridNode node && visited.add(current) && visited.size() <= MAX_ROUTE_NODES) {
            limits.add(new ChannelBudget.Limit(node, node.getMaxChannels() - node.getUsedChannels()));
            if (node.getConnections()
                .isEmpty()) break;
            IPathItem parent = node.getControllerRoute();
            if (!(parent instanceof IGridConnection connection)) break;
            IGridNode next = connection.getOtherSide(node);
            // Only the controller-directed connection is usable; a loop/non-tree edge is not a spare route.
            if (parent.getControllerRoute() != next) break;
            if (controller.test(next)) {
                ForgeDirection face = connection.getDirection(next);
                int used = 0;
                for (IGridConnection edge : next.getConnections()) {
                    if (edge.getDirection(next) == face && !controller.test(edge.getOtherSide(next)))
                        used += edge.getUsedChannels();
                }
                limits.add(new ChannelBudget.Limit(new ControllerFace(next, face), 32 - used));
                return new Route(state, limits, visited);
            }
            current = next;
        }
        // No trustworthy controller route: wait for AE to publish a valid route instead of claiming spare channels.
        limits.add(new ChannelBudget.Limit(start, 0));
        return new Route(state, limits, visited);
    }

    private static int adHocDemand(IGrid grid) {
        Set<IGridNode> ignored = Collections.newSetFromMap(new IdentityHashMap<>());
        int demand = 0;
        boolean compressed = false;
        boolean cannotCarryCompressed = false;
        for (IGridNode node : grid.getNodes()) {
            compressed |= node.hasFlag(GridFlags.COMPRESSED_CHANNEL);
            cannotCarryCompressed |= node.hasFlag(GridFlags.CANNOT_CARRY_COMPRESSED);
            if (!node.hasFlag(GridFlags.REQUIRE_CHANNEL) || !ignored.add(node)) continue;
            demand++;
            if (node.hasFlag(GridFlags.MULTIBLOCK) && node.getGridBlock() instanceof IGridMultiblock multiblock) {
                Iterator<IGridNode> members = multiblock.getMultiblockNodes();
                while (members.hasNext()) ignored.add(members.next());
            }
        }
        return compressed && cannotCarryCompressed ? Math.max(8, demand) : demand;
    }

    private static final class GridState {

        private final IPathingGrid pathing;
        private final String status;
        private ChannelBudget.Limit adHoc;
        private int connections;

        private GridState(IGrid grid) {
            pathing = grid.getCache(IPathingGrid.class);
            IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
            status = pathing.isNetworkBooting() ? "waiting"
                : pathing.getControllerState() == ControllerState.CONTROLLER_CONFLICT ? "controller_conflict"
                    : !energy.isNetworkPowered() ? "no_power" : "online";
        }
    }

    private static final class Route {

        private final GridState grid;
        private final List<ChannelBudget.Limit> limits;
        private final Set<IGridNode> path;

        private Route(GridState grid, List<ChannelBudget.Limit> limits) {
            this(grid, limits, Collections.emptySet());
        }

        private Route(GridState grid, List<ChannelBudget.Limit> limits, Set<IGridNode> path) {
            this.grid = grid;
            this.limits = limits;
            this.path = path;
        }
    }

    private static final class ControllerFace {

        private final IGridNode node;
        private final ForgeDirection face;

        private ControllerFace(IGridNode node, ForgeDirection face) {
            this.node = node;
            this.face = face;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof ControllerFace key && node == key.node && face == key.face;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(node) * 31 + face.ordinal();
        }
    }
}
