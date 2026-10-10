package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

import appeng.api.networking.GridFlags;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.pathing.ControllerState;
import appeng.api.networking.pathing.IPathingGrid;
import appeng.api.util.IReadOnlyCollection;
import appeng.me.GridNode;
import appeng.me.pathfinding.IPathItem;
import appeng.util.ReadOnlyCollection;

/** Real GridNode/IPathItem types with in-memory routes, without world access or modifying AE's routing counters. */
public class WirelessChannelsTest {

    @Test
    public void usageDoesNotMultiplySharedTrunkCapacityOrConsumeSchedulerReservations() {
        Network network = new Network();
        Node trunk = network.node(32, 10);
        network.parent(trunk, network.controller, ForgeDirection.NORTH, 10);
        Node a = network.node(32, 4), b = network.node(32, 6);
        network.parent(a, trunk, ForgeDirection.SOUTH, 4);
        network.parent(b, trunk, ForgeDirection.EAST, 6);
        WirelessChannels channels = network.channels();
        assertUsage(4, 26, channels.usage(Collections.singletonList(a)));
        assertUsage(10, 32, channels.usage(Arrays.asList(a, b, a, null)));
        assertEquals(22, channels.available(a));
        assertTrue(channels.reserve(a));
        assertUsage(10, 32, channels.usage(Arrays.asList(b, a)));
        assertEquals(21, channels.available(b));
    }

    @Test
    public void usageAddsIndependentFacesButRespectsOrdinaryCableAndOtherDevices() {
        Network network = new Network();
        Node a = network.node(32, 3), b = network.node(32, 5);
        network.parent(a, network.controller, ForgeDirection.NORTH, 3);
        network.parent(b, network.controller, ForgeDirection.SOUTH, 5);
        assertUsage(
            8,
            64,
            network.channels()
                .usage(Arrays.asList(a, b)));
        Node cable = network.node(8, 6);
        network.parent(cable, network.controller, ForgeDirection.EAST, 6);
        Node point = network.node(32, 2);
        network.parent(point, cable, ForgeDirection.WEST, 2);
        assertUsage(
            2,
            4,
            network.channels()
                .usage(Collections.singletonList(point)));
    }

    @Test
    public void usageCountsSameControllerFaceAndSeriesAccessPointsOnlyOnce() {
        Network network = new Network();
        Node upstream = network.node(32, 10), downstream = network.node(32, 4);
        network.parent(upstream, network.controller, ForgeDirection.NORTH, 10);
        network.parent(downstream, upstream, ForgeDirection.SOUTH, 4);
        assertUsage(
            10,
            32,
            network.channels()
                .usage(Arrays.asList(downstream, upstream)));
        Node sameFace = network.node(32, 6);
        network.parent(sameFace, network.controller, ForgeDirection.NORTH, 6);
        assertUsage(
            16,
            32,
            network.channels()
                .usage(Arrays.asList(sameFace, upstream, downstream)));
    }

    @Test
    public void usageCountsAdHocGridOnceAndReportsInfiniteChannelsWithoutOverflow() {
        Network network = new Network();
        network.state = ControllerState.NO_CONTROLLER;
        Node a = network.node(32, 7), b = network.node(32, 7);
        for (int i = 0; i < 7; i++) network.node(8, 7).flags.add(GridFlags.REQUIRE_CHANNEL);
        assertUsage(
            7,
            8,
            network.channels()
                .usage(Arrays.asList(a, b)));
        Network unlimited = new Network();
        Node x = unlimited.node(Integer.MAX_VALUE, 0), y = unlimited.node(Integer.MAX_VALUE, 0);
        WirelessChannels.Usage usage = unlimited.channels()
            .usage(Arrays.asList(x, y));
        assertUsage(0, Integer.MAX_VALUE, usage);
        assertEquals("0/∞", usage.format());
    }

    @Test
    public void usageOfUnloadedUnpoweredOrUnsettledPointsIsZero() {
        Network network = new Network();
        Node point = network.node(32, 4);
        network.parent(point, network.controller, ForgeDirection.NORTH, 4);
        network.booting = true;
        assertUsage(
            0,
            0,
            network.channels()
                .usage(Collections.singletonList(point)));
        network.booting = false;
        network.powered = false;
        assertUsage(
            0,
            0,
            network.channels()
                .usage(Collections.singletonList(point)));
        assertUsage(
            0,
            0,
            network.channels()
                .usage(Collections.singletonList(null)));
    }

    private static void assertUsage(int used, int total, WirelessChannels.Usage usage) {
        assertEquals(used, usage.used);
        assertEquals(total, usage.total);
    }

    @Test
    public void sharedDenseTrunkLimitsBothAccessPointsEvenWhenTheirOwnNodesAreEmpty() {
        Network network = new Network();
        Node trunk = network.node(32, 30);
        network.parent(trunk, network.controller, ForgeDirection.NORTH, 30);
        Node first = network.node(32, 0);
        Node second = network.node(32, 0);
        network.parent(first, trunk, ForgeDirection.SOUTH, 0);
        network.parent(second, trunk, ForgeDirection.EAST, 0);
        WirelessChannels channels = network.channels();
        assertEquals(2, channels.available(first));
        assertTrue(channels.reserve(first));
        assertEquals(1, channels.available(second));
        assertTrue(channels.reserve(second));
        assertEquals(0, channels.available(first));
        assertFalse(channels.reserve(first));
    }

    @Test
    public void distinctControllerFacesHaveIndependentCapacityButSameFaceIsShared() {
        Network network = new Network();
        Node first = network.node(32, 0);
        Node second = network.node(32, 0);
        network.parent(first, network.controller, ForgeDirection.NORTH, 0);
        network.parent(second, network.controller, ForgeDirection.SOUTH, 0);
        WirelessChannels channels = network.channels();
        assertEquals(32, channels.available(first));
        assertTrue(channels.reserve(first));
        assertEquals(31, channels.available(first));
        assertEquals(32, channels.available(second));

        Network sameFace = new Network();
        Node a = sameFace.node(32, 15);
        Node b = sameFace.node(32, 16);
        sameFace.parent(a, sameFace.controller, ForgeDirection.NORTH, 15);
        sameFace.parent(b, sameFace.controller, ForgeDirection.NORTH, 16);
        channels = sameFace.channels();
        assertEquals(1, channels.available(a));
        assertTrue(channels.reserve(a));
        assertEquals(0, channels.available(b));
    }

    @Test
    public void ordinaryCableCanBlockAFreeDenseAccessPoint() {
        Network network = new Network();
        Node cable = network.node(8, 8);
        network.parent(cable, network.controller, ForgeDirection.WEST, 8);
        Node access = network.node(32, 0);
        network.parent(access, cable, ForgeDirection.EAST, 0);
        assertEquals(
            0,
            network.channels()
                .available(access));
    }

    @Test
    public void unavailableNetworksNeverReserveChannelsAndStatusesIdentifyTheReason() {
        Network network = new Network();
        Node access = network.node(32, 0);
        network.parent(access, network.controller, ForgeDirection.EAST, 0);
        network.booting = true;
        WirelessChannels channels = network.channels();
        assertEquals("waiting", channels.status(access));
        assertFalse(channels.reserve(access));
        network.booting = false;
        network.powered = false;
        channels = network.channels();
        assertEquals("no_power", channels.status(access));
        assertEquals(0, channels.available(access));
        network.powered = true;
        network.state = ControllerState.CONTROLLER_CONFLICT;
        channels = network.channels();
        assertEquals("controller_conflict", channels.status(access));
        assertFalse(channels.reserve(access));
    }

    @Test
    public void noControllerLimitCountsDemandEvenIfAnOverloadedNetworkHasZeroGrantedChannels() {
        Network network = new Network();
        network.state = ControllerState.NO_CONTROLLER;
        Node a = network.node(32, 0);
        Node b = network.node(32, 0);
        for (int i = 0; i < 7; i++) network.node(8, 0).flags.add(GridFlags.REQUIRE_CHANNEL);
        WirelessChannels channels = network.channels();
        assertEquals(1, channels.available(a));
        assertTrue(channels.reserve(a));
        assertEquals(0, channels.available(b));
        network.node(8, 0).flags.add(GridFlags.REQUIRE_CHANNEL);
        network.node(8, 0).flags.add(GridFlags.REQUIRE_CHANNEL);
        assertEquals(
            0,
            network.channels()
                .available(a));
    }

    @Test
    public void malformedLoopsAreRejectedAndNewConnectionsAreBatchedPerGrid() {
        Network network = new Network();
        Node a = network.node(32, 0);
        Node b = network.node(32, 0);
        network.parent(a, b, ForgeDirection.NORTH, 0);
        network.parent(b, a, ForgeDirection.SOUTH, 0);
        assertEquals(
            0,
            network.channels()
                .available(a));

        Network valid = new Network();
        Node access = valid.node(32, 0);
        valid.parent(access, valid.controller, ForgeDirection.NORTH, 0);
        WirelessChannels channels = valid.channels();
        for (int i = 0; i < 8; i++) assertTrue(channels.reserve(access));
        assertEquals(24, channels.available(access));
        assertFalse(
            "Wait for AE to settle rather than reconnecting every pending hatch in one tick",
            channels.reserve(access));
    }

    private static final class Network {

        private final List<IGridNode> nodes = new ArrayList<>();
        private boolean booting;
        private boolean powered = true;
        private ControllerState state = ControllerState.CONTROLLER_ONLINE;
        private final IPathingGrid pathing = (IPathingGrid) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IPathingGrid.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("isNetworkBooting")) return booting;
                if (method.getName()
                    .equals("getControllerState")) return state;
                throw new UnsupportedOperationException(method.getName());
            });
        private final IEnergyGrid energy = (IEnergyGrid) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IEnergyGrid.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("isNetworkPowered")) return powered;
                throw new UnsupportedOperationException(method.getName());
            });
        private final IGrid grid = (IGrid) Proxy
            .newProxyInstance(getClass().getClassLoader(), new Class<?>[] { IGrid.class }, (proxy, method, args) -> {
                if (method.getName()
                    .equals("getCache")) return args[0] == IPathingGrid.class ? pathing : energy;
                if (method.getName()
                    .equals("getNodes")) return new ReadOnlyCollection<>(nodes);
                throw new UnsupportedOperationException(method.getName());
            });
        private final Node controller = node(32, 0);

        private Node node(int max, int used) {
            Node node = new Node(grid, max, used);
            nodes.add(node);
            return node;
        }

        private WirelessChannels channels() {
            return new WirelessChannels(node -> node == controller);
        }

        private void parent(Node child, Node parent, ForgeDirection controllerFace, int used) {
            IGridConnection edge = (IGridConnection) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { IGridConnection.class, IPathItem.class },
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getOtherSide":
                            return args[0] == child ? parent : child;
                        case "getControllerRoute":
                            return parent;
                        case "getDirection":
                            return args[0] == parent ? controllerFace : controllerFace.getOpposite();
                        case "getUsedChannels":
                            return used;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
            child.route = (IPathItem) edge;
            child.edges.add(edge);
            parent.edges.add(edge);
        }
    }

    private static final class Node extends GridNode {

        private final IGrid grid;
        private final int max;
        private final int used;
        private final List<IGridConnection> edges = new ArrayList<>();
        private final EnumSet<GridFlags> flags = EnumSet.noneOf(GridFlags.class);
        private IPathItem route;

        private Node(IGrid grid, int max, int used) {
            super(null);
            this.grid = grid;
            this.max = max;
            this.used = used;
        }

        @Override
        public IGrid getGrid() {
            return grid;
        }

        @Override
        public int getMaxChannels() {
            return max;
        }

        @Override
        public int getUsedChannels() {
            return used;
        }

        @Override
        public IReadOnlyCollection<IGridConnection> getConnections() {
            return new ReadOnlyCollection<>(edges);
        }

        @Override
        public IPathItem getControllerRoute() {
            return route;
        }

        @Override
        public boolean hasFlag(GridFlags flag) {
            return flags.contains(flag);
        }
    }
}
