package dev.gtnh.factoryautomation.vacuum;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.common.tileentities.machines.multi.nanochip.MTENanochipAssemblyComplex;
import gregtech.common.tileentities.machines.multi.nanochip.factory.VacuumFactoryElement;
import gregtech.common.tileentities.machines.multi.nanochip.factory.VacuumFactoryGrid;
import gregtech.common.tileentities.machines.multi.nanochip.hatches.MTEHatchVacuumConveyorInput;

/** Server-thread-only virtual edges. Native GT networks still own packet transfer and output ambiguity checks. */
public final class WirelessVacuumLinks {

    private static final Map<WirelessVacuumEndpoint, Channel> LOADED = new IdentityHashMap<>();
    private static final Map<Channel, Set<WirelessVacuumEndpoint>> CHANNELS = new HashMap<>();

    private WirelessVacuumLinks() {}

    static void load(WirelessVacuumEndpoint endpoint) {
        IGregTechTileEntity base = endpoint.getBaseMetaTileEntity();
        if (base == null || !base.isServerSide()) return;
        if (!LOADED.containsKey(endpoint)) LOADED.put(endpoint, null);
        update(endpoint);
    }

    static void update(WirelessVacuumEndpoint endpoint) {
        if (!LOADED.containsKey(endpoint)) return;
        endpoint.vacuumBinding()
            .registerColor();
        Channel previous = LOADED.get(endpoint);
        Channel current = channel(endpoint);
        if (java.util.Objects.equals(previous, current)) return;
        remove(previous, endpoint);
        LOADED.put(endpoint, current);
        if (current != null) CHANNELS.computeIfAbsent(current, ignored -> new HashSet<>())
            .add(endpoint);
        // Updating this vertex updates both directions of every affected edge, including old-color peers.
        VacuumFactoryGrid.INSTANCE.updateElement(endpoint);
    }

    static void unload(WirelessVacuumEndpoint endpoint) {
        remove(LOADED.remove(endpoint), endpoint);
        // The native hatch's onUnload/onRemoval removes its vertex and splits the remaining networks.
    }

    static void neighbours(WirelessVacuumEndpoint endpoint, Collection<VacuumFactoryElement> neighbours) {
        Channel current = channel(endpoint);
        if (current == null || !current.equals(LOADED.get(endpoint))) return;
        Set<WirelessVacuumEndpoint> peers = CHANNELS.get(current);
        if (peers == null) return;
        boolean input = endpoint instanceof MTEHatchVacuumConveyorInput;
        for (WirelessVacuumEndpoint peer : peers) {
            if (peer != endpoint && input != (peer instanceof MTEHatchVacuumConveyorInput)
                && current.equals(channel(peer))) neighbours.add(peer);
        }
    }

    private static Channel channel(WirelessVacuumEndpoint endpoint) {
        IGregTechTileEntity base = endpoint.getBaseMetaTileEntity();
        if (base == null || !base.isServerSide() || base.isDead() || base.getMetaTileEntity() != endpoint) return null;
        byte color = base.getColorization();
        UUID identity = endpoint.vacuumBinding()
            .channel();
        MTENanochipAssemblyComplex controller = endpoint.wirelessController();
        if (identity == null || color < 0 || color > 15 || controller == null || !controller.isValid()) return null;
        return new Channel(controller, color, identity);
    }

    public static void refresh() {
        for (WirelessVacuumEndpoint endpoint : new HashSet<>(LOADED.keySet())) update(endpoint);
    }

    private static void remove(Channel channel, WirelessVacuumEndpoint endpoint) {
        Set<WirelessVacuumEndpoint> peers = CHANNELS.get(channel);
        if (peers == null) return;
        peers.remove(endpoint);
        if (peers.isEmpty()) CHANNELS.remove(channel);
    }

    public static void clear() {
        LOADED.clear();
        CHANNELS.clear();
    }

    private static final class Channel {

        private final MTENanochipAssemblyComplex controller;
        private final byte color;
        private final UUID identity;

        private Channel(MTENanochipAssemblyComplex controller, byte color, UUID identity) {
            this.controller = controller;
            this.color = color;
            this.identity = identity;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Channel channel && channel.controller == controller
                && channel.color == color
                && channel.identity.equals(identity);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * System.identityHashCode(controller) + color) + identity.hashCode();
        }
    }
}
