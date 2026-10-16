package dev.gtnh.factoryautomation.ae.web;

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
import java.util.function.BiPredicate;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.IFluidHandler;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import appeng.api.config.AccessRestriction;
import appeng.api.config.FuzzyMode;
import appeng.api.config.IncludeExclude;
import appeng.api.config.RedstoneMode;
import appeng.api.config.SecurityPermissions;
import appeng.api.config.Settings;
import appeng.api.config.Upgrades;
import appeng.api.config.YesNo;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.parts.IPart;
import appeng.api.parts.PartItemStack;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.helpers.IInterfaceHost;
import appeng.me.cache.NetworkMonitor;
import appeng.me.storage.MEInventoryHandler;
import appeng.me.storage.MEPassThrough;
import appeng.parts.AEBasePart;
import appeng.parts.automation.PartBaseExportBus;
import appeng.parts.automation.PartBaseImportBus;
import appeng.parts.automation.PartSharedItemBus;
import appeng.parts.misc.PartStorageBus;
import appeng.tile.inventory.IAEStackInventory;
import appeng.util.InventoryAdaptor;
import appeng.util.Platform;
import appeng.util.prioitylist.IPartitionList;
import appeng.util.prioitylist.OreFilteredList;
import dev.gtnh.factoryautomation.ae.CategoryCardSettings;
import dev.gtnh.factoryautomation.ae.CategoryCards;
import dev.gtnh.factoryautomation.ae.CategoryPartitionList;
import dev.gtnh.factoryautomation.ae.diagnostic.TransferObservations;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessBus;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebJson;
import dev.gtnh.portprobe.api.web.WebUser;

/** Resource-specific connections, built from registered AE nodes on the server thread. */
final class AeWebTransfers {

    static final int MAX_NETWORKS = 64;
    static final int MAX_PORTS = 4096;
    static final int MAX_NODES = 128;
    static final int MAX_EDGES = 256;

    static JsonObject view(WebUser user, TileWebInterface root, JsonObject parameters) throws Exception {
        IAEStack<?> resource = AeWebResources.stack(WebJson.text(parameters, "key", ""));
        if (!resource.isItem() && !resource.isFluid()) throw new WebFailure(400, "unsupported_transfer_resource");
        String direction = WebJson.text(parameters, "direction", "out");
        if (!direction.equals("out") && !direction.equals("in") && !direction.equals("both"))
            throw new WebFailure(400, "invalid_request");
        Scan scan = new Scan(resource);
        scan.addNetwork(root);
        for (TileWebInterface tile : AeWebServer.tiles.values()) {
            if (scan.networks.size() >= MAX_NETWORKS) {
                scan.limited = true;
                break;
            }
            if (AeWebServer.allowed(tile, user, SecurityPermissions.EXTRACT)) scan.addNetwork(tile);
        }
        BiPredicate<IGrid, TileEntity> access = (grid, anchor) -> discoverable(grid, anchor, user);
        Set<IGrid> discovered = Collections.newSetFromMap(new IdentityHashMap<>());
        while (discovered.size() < scan.networks.size()) {
            IGrid next = null;
            for (IGrid candidate : scan.networks.keySet()) if (!discovered.contains(candidate)) {
                next = candidate;
                break;
            }
            discovered.add(next);
            scan.discover(next, access);
        }
        for (IGrid grid : scan.networks.keySet()) {
            scan.scan(grid);
        }
        return scan.result(
            networkId(
                root.getProxy()
                    .getGrid()),
            direction);
    }

    private static String networkId(IGrid grid) {
        return "network:" + grid.getId();
    }

    static boolean discoverable(IGrid grid, TileEntity anchor, WebUser user) {
        boolean explicit = false;
        for (TileWebInterface tile : AeWebServer.tiles.values()) {
            IGridNode node = tile.getActionableNode();
            if (node == null || node.getGrid() != grid) continue;
            explicit = true;
            if (AeWebServer.allowed(tile, user, SecurityPermissions.EXTRACT)) return true;
        }
        if (explicit || !(anchor.getWorldObj() instanceof net.minecraft.world.WorldServer world)) return false;
        try {
            return AeWebServer.gridAccess(grid, world, user, SecurityPermissions.EXTRACT) == AeWebServer.Access.READY;
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    static final class Scan {

        final IAEStack<?> resource;
        final Map<IGrid, TileWebInterface> networks = new IdentityHashMap<>();
        final Map<String, JsonObject> nodes = new LinkedHashMap<>();
        final List<Port> edges = new ArrayList<>();
        int ports, skipped, discoveryPorts;
        boolean limited;

        Scan(IAEStack<?> resource) {
            this.resource = resource;
        }

        void discover(IGrid source, BiPredicate<IGrid, TileEntity> access) {
            for (Class<? extends IGridHost> type : source.getMachinesClasses()) {
                if (!IInterfaceHost.class.isAssignableFrom(type) && !PartStorageBus.class.isAssignableFrom(type)
                    && !PartSharedItemBus.class.isAssignableFrom(type)) continue;
                for (IGridNode node : source.getMachines(type)) {
                    if (++discoveryPorts > MAX_PORTS) {
                        limited = true;
                        return;
                    }
                    try {
                        if (node.getMachine() instanceof IInterfaceHost host) discover(host, source, access);
                        else if (node.getMachine() instanceof AEBasePart bus) {
                            if (!supports(bus)) continue;
                            TileEntity target = target(bus, false);
                            if (target == null) continue;
                            Object attached = target instanceof IInterfaceHost ? target
                                : Platform.getPartFromTE(
                                    target,
                                    bus.getSide()
                                        .getOpposite());
                            if (attached instanceof IInterfaceHost host && host.getActionableNode() != null)
                                addDiscovered(
                                    host.getActionableNode()
                                        .getGrid(),
                                    target,
                                    access);
                            if (bus instanceof PartStorageBus storage) {
                                IGrid other = connectedGrid(storage.getInternalHandler());
                                if (other == null) other = storage.getConnectedGrid();
                                if (other != null && other != source) addDiscovered(other, target, access);
                            }
                            if (!(attached instanceof IInterfaceHost))
                                discoverNeighbors(target, source, ForgeDirection.UNKNOWN, access);
                        }
                    } catch (RuntimeException | LinkageError unavailable) {
                        skipped++;
                    }
                }
            }
        }

        void discover(IInterfaceHost host, IGrid source, BiPredicate<IGrid, TileEntity> access) {
            discoverNeighbors(
                host.getTileEntity(),
                source,
                host instanceof AEBasePart part ? part.getSide() : ForgeDirection.UNKNOWN,
                access);
        }

        private void discoverNeighbors(TileEntity tile, IGrid source, ForgeDirection facing,
            BiPredicate<IGrid, TileEntity> access) {
            if (tile == null || tile.getWorldObj() == null) return;
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                if (facing != ForgeDirection.UNKNOWN && facing != side) continue;
                int x = tile.xCoord + side.offsetX, y = tile.yCoord + side.offsetY, z = tile.zCoord + side.offsetZ;
                if (!tile.getWorldObj()
                    .blockExists(x, y, z)) continue;
                TileEntity neighbor = tile.getWorldObj()
                    .getTileEntity(x, y, z);
                if (neighbor == null) continue;
                IPart part = Platform.getPartFromTE(neighbor, side.getOpposite());
                if (!(part instanceof PartStorageBus) && !(part instanceof PartSharedItemBus<?>)) continue;
                AEBasePart bus = (AEBasePart) part;
                if (!supports(bus)) continue;
                IGridNode node = bus.getActionableNode();
                if (node != null && node.getGrid() != source) addDiscovered(node.getGrid(), neighbor, access);
            }
        }

        private void addDiscovered(IGrid grid, TileEntity anchor, BiPredicate<IGrid, TileEntity> access) {
            if (grid == null || networks.containsKey(grid)) return;
            if (networks.size() >= MAX_NETWORKS) {
                limited = true;
                return;
            }
            if (!access.test(grid, anchor)) {
                skipped++;
                return;
            }
            networks.put(grid, null);
            JsonObject row = location(anchor, "network", "AE 子网");
            row.addProperty("id", networkId(grid));
            row.addProperty("discovered", true);
            nodes.put(networkId(grid), row);
        }

        void addNetwork(TileWebInterface tile) throws Exception {
            IGrid grid = tile.getProxy()
                .getGrid();
            if (networks.containsKey(grid)) return;
            networks.put(grid, tile);
            JsonObject node = location(tile, "network", tile.label);
            node.addProperty("id", networkId(grid));
            node.addProperty("device", tile.id.toString());
            nodes.put(networkId(grid), node);
        }

        void scan(IGrid grid) {
            for (Class<? extends IGridHost> type : grid.getMachinesClasses()) {
                if (!PartStorageBus.class.isAssignableFrom(type) && !PartSharedItemBus.class.isAssignableFrom(type))
                    continue;
                for (IGridNode node : grid.getMachines(type)) {
                    if (ports >= MAX_PORTS) {
                        limited = true;
                        return;
                    }
                    ports++;
                    try {
                        if (node.getMachine() instanceof PartStorageBus bus) storage(grid, node, bus);
                        else if (node.getMachine() instanceof PartSharedItemBus<?>bus) automation(grid, node, bus);
                    } catch (RuntimeException | LinkageError unavailable) {
                        skipped++;
                    }
                }
            }
        }

        TileEntity target(AEBasePart bus) {
            return target(bus, true);
        }

        private boolean supports(AEBasePart bus) {
            return resource.getStackType()
                .getId()
                .equals(
                    (bus instanceof PartStorageBus storage ? storage.getStackType()
                        : ((PartSharedItemBus<?>) bus).getStackType()).getId());
        }

        private TileEntity target(AEBasePart bus, boolean report) {
            TileEntity host = bus.getHost()
                .getTile();
            ForgeDirection side = bus.getSide();
            int x = host.xCoord + side.offsetX, y = host.yCoord + side.offsetY, z = host.zCoord + side.offsetZ;
            if (!host.getWorldObj()
                .blockExists(x, y, z)) {
                if (report) skipped++;
                return null;
            }
            return host.getWorldObj()
                .getTileEntity(x, y, z);
        }

        String container(AEBasePart bus, TileEntity target) {
            ForgeDirection face = bus.getSide()
                .getOpposite();
            Object attached = target instanceof IInterfaceHost ? target : Platform.getPartFromTE(target, face);
            if (attached instanceof IInterfaceHost host) {
                IGridNode node = host.getActionableNode();
                if (node == null || !networks.containsKey(node.getGrid())) {
                    skipped++;
                    return null;
                }
            }
            // Preserve buffers as actual intermediate nodes; two observations at a chest are not one atomic transfer.
            String id = "container:" + target.getWorldObj().provider.dimensionId
                + ":"
                + target.xCoord
                + ":"
                + target.yCoord
                + ":"
                + target.zCoord
                + (attached instanceof IPart ? ":" + face.ordinal() : "");
            if (!nodes.containsKey(id)) {
                JsonObject row = location(target, "container", attached instanceof IInterfaceHost ? "ME 接口缓冲" : "外部容器");
                row.addProperty("id", id);
                if (attached instanceof IInterfaceHost host) row.addProperty(
                    "network",
                    nodes.get(
                        networkId(
                            host.getActionableNode()
                                .getGrid()))
                        .get("name")
                        .getAsString());
                nodes.put(id, row);
            }
            return id;
        }

        void storage(IGrid grid, IGridNode node, PartStorageBus bus) {
            if (!resource.getStackType()
                .getId()
                .equals(
                    bus.getStackType()
                        .getId()))
                return;
            TileEntity target = target(bus);
            if (target == null) return;
            MEInventoryHandler<?> handler = bus.getInternalHandler();
            if (handler == null) return;
            IGrid other = connectedGrid(handler);
            if (other == null) other = bus.getConnectedGrid();
            if (other != null && !networks.containsKey(other)) {
                skipped++;
                return;
            }
            String from = networkId(grid), to = other == null ? container(bus, target) : networkId(other);
            if (to == null || to.equals(from)) return;
            if (storageAllows(handler, resource, true))
                edges.add(new Port(bus, handler, true, to, from, "storage-read", node.isActive(), ""));
            if (storageAllows(handler, resource, false))
                edges.add(new Port(bus, handler, false, from, to, "storage-write", node.isActive(), ""));
        }

        void automation(IGrid grid, IGridNode node, PartSharedItemBus<?> bus) {
            if (!resource.getStackType()
                .getId()
                .equals(
                    bus.getStackType()
                        .getId())
                || !automationAllows(bus, resource)) return;
            boolean importing = bus instanceof PartBaseImportBus;
            if (!importing && !(bus instanceof PartBaseExportBus)) return;
            TileEntity target = target(bus);
            if (target == null) return;
            if (importing && resource.isFluid()) {
                if (!(target instanceof IFluidHandler)) return;
            } else {
                int flags = resource.isFluid() ? InventoryAdaptor.ALLOW_FLUIDS : InventoryAdaptor.ALLOW_ITEMS;
                flags |= importing ? InventoryAdaptor.FOR_EXTRACTS : InventoryAdaptor.FOR_INSERTS;
                if (InventoryAdaptor.getAdaptor(
                    target,
                    bus.getSide()
                        .getOpposite(),
                    flags) == null) return;
            }
            String external = container(bus, target);
            if (external == null) return;
            String from = importing ? external : networkId(grid), to = importing ? networkId(grid) : external;
            RedstoneMode mode = bus.getRSMode();
            String condition = mode == RedstoneMode.IGNORE ? "" : "受红石控制";
            if (!importing && bus.getConfigManager()
                .getSetting(Settings.CRAFT_ONLY) == YesNo.YES)
                condition = condition.isEmpty() ? "仅输出合成产物" : condition + "；仅输出合成产物";
            edges.add(new Port(bus, bus, false, from, to, importing ? "import" : "export", node.isActive(), condition));
        }

        JsonObject result(String root, String direction) {
            List<Port> selected = reachable(root, edges, direction);
            Set<String> visible = new LinkedHashSet<>();
            visible.add(root);
            JsonArray links = new JsonArray(), rows = new JsonArray();
            for (Port port : selected) {
                int added = (visible.contains(port.from) ? 0 : 1) + (visible.contains(port.to) ? 0 : 1);
                if (links.size() >= MAX_EDGES || visible.size() + added > MAX_NODES) {
                    limited = true;
                    break;
                }
                visible.add(port.from);
                visible.add(port.to);
                links.add(port.json(resource));
            }
            int count = 0;
            for (String id : visible) {
                JsonObject row = nodes.get(id);
                if (row == null) continue;
                if (row.get("kind")
                    .getAsString()
                    .equals("network")) count++;
                rows.add(row);
            }
            JsonObject result = new JsonObject();
            result.add("resource", AeWebResources.describe(resource, 1));
            result.addProperty("root", root);
            result.addProperty("direction", direction);
            result.add("nodes", rows);
            result.add("edges", links);
            result.addProperty("networkCount", count);
            result.addProperty("scannedNetworks", networks.size());
            result.addProperty("scannedPorts", ports);
            result.addProperty("skipped", skipped);
            result.addProperty("limited", limited);
            result.addProperty("complete", !limited && skipped == 0);
            result.addProperty("capturedAt", Long.toString(System.currentTimeMillis()));
            return result;
        }
    }

    static final class Port {

        final AEBasePart bus;
        final Object observer;
        final boolean extraction;
        final String from, to, kind, condition;
        final boolean active;

        Port(AEBasePart bus, Object observer, boolean extraction, String from, String to, String kind, boolean active,
            String condition) {
            this.bus = bus;
            this.observer = observer;
            this.extraction = extraction;
            this.from = from;
            this.to = to;
            this.kind = kind;
            this.active = active;
            this.condition = condition;
        }

        JsonObject json(IAEStack<?> resource) {
            TileEntity tile = bus.getHost()
                .getTile();
            String id = tile.getWorldObj().provider.dimensionId + ":"
                + tile.xCoord
                + ":"
                + tile.yCoord
                + ":"
                + tile.zCoord
                + ":"
                + bus.getSide()
                    .ordinal()
                + ":"
                + kind
                + ":"
                + from
                + ":"
                + to;
            JsonObject row = location(tile, kind, kind);
            row.addProperty("id", id);
            row.addProperty("from", from);
            row.addProperty("to", to);
            row.addProperty(
                "side",
                bus.getSide()
                    .name());
            row.addProperty("active", active);
            row.addProperty("condition", condition);
            row.addProperty("wireless", tile instanceof TileWirelessBus);
            ItemStack item = bus.getItemStack(PartItemStack.Network);
            if (item != null) row.add("display", WebCatalog.describe(item, 1));
            TransferObservations.Counter counter = TransferObservations.watch(observer, resource, id, extraction);
            row.addProperty("observing", counter != null && active);
            row.addProperty("amount", counter == null ? "0" : counter.amount.toString());
            row.addProperty("started", counter == null ? "0" : Long.toString(counter.started));
            row.addProperty("lastTransfer", counter == null ? "0" : Long.toString(counter.lastTransfer));
            return row;
        }
    }

    static List<Port> reachable(String root, List<Port> edges, String direction) {
        Map<String, List<Port>> outgoing = new LinkedHashMap<>(), incoming = new LinkedHashMap<>();
        for (Port edge : edges) {
            outgoing.computeIfAbsent(edge.from, ignored -> new ArrayList<>())
                .add(edge);
            incoming.computeIfAbsent(edge.to, ignored -> new ArrayList<>())
                .add(edge);
        }
        Set<Port> selected = new LinkedHashSet<>();
        for (boolean forward : new boolean[] { true, false }) {
            if (forward && direction.equals("in") || !forward && direction.equals("out")) continue;
            Set<String> seen = new LinkedHashSet<>();
            Deque<String> pending = new ArrayDeque<>();
            pending.add(root);
            while (!pending.isEmpty()) {
                String id = pending.removeFirst();
                if (!seen.add(id)) continue;
                for (Port edge : (forward ? outgoing : incoming).getOrDefault(id, Collections.emptyList())) {
                    selected.add(edge);
                    pending.addLast(forward ? edge.to : edge.from);
                }
            }
        }
        return new ArrayList<>(selected);
    }

    static IGrid connectedGrid(IMEInventory<?> inventory) {
        Set<IMEInventory<?>> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        while (inventory != null && visited.size() < 32 && visited.add(inventory)) {
            if (inventory instanceof NetworkMonitor<?>monitor) return monitor.getGrid();
            if (inventory instanceof MEInventoryHandler<?>handler) inventory = handler.getInternal();
            else if (inventory instanceof MEPassThrough<?>pass) inventory = pass.getInternal();
            else break;
        }
        return null;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    static boolean storageAllows(MEInventoryHandler handler, IAEStack<?> resource, boolean extraction) {
        if (!handler.getAccess()
            .hasPermission(extraction ? AccessRestriction.READ : AccessRestriction.WRITE)) return false;
        if (extraction) {
            return !handler.isExtractFilterActive() || handler.getExtractPartitionList()
                .isEmpty()
                || handler.getExtractFilterCondition()
                    .test(resource);
        }
        IPartitionList partition = handler.getPartitionList();
        boolean listed = partition.isListed(resource);
        return handler.getWhitelist() == IncludeExclude.BLACKLIST ? !listed : partition.isEmpty() || listed;
    }

    static boolean automationAllows(PartSharedItemBus<?> bus, IAEStack<?> resource) {
        boolean importing = bus instanceof PartBaseImportBus;
        ItemStack category = CategoryCards.installed(bus);
        if (category != null) return resource instanceof IAEItemStack item
            && CategoryPartitionList.matches(CategoryCardSettings.read(category), item.getItemStack());
        if (bus.getInstalledUpgrades(Upgrades.ORE_FILTER) > 0) return resource instanceof IAEItemStack item
            && !bus.getFilter()
                .isEmpty()
            && OreFilteredList.makeFilter(bus.getFilter())
                .test(item);
        IAEStackInventory config = bus.getAEInventoryByName(StorageName.CONFIG);
        int slots = resource.isFluid() && importing ? config.getSizeInventory()
            : Math.min(config.getSizeInventory(), 1 + bus.getInstalledUpgrades(Upgrades.CAPACITY) * 4);
        boolean configured = false;
        for (int i = 0; i < slots; i++) {
            IAEStack<?> candidate = config.getAEStackInSlot(i);
            if (candidate == null) continue;
            configured = true;
            if (resource.isSameType((Object) candidate)) return true;
            if (resource.isItem() && bus.getInstalledUpgrades(Upgrades.FUZZY) > 0
                && resource.fuzzyComparison(
                    candidate,
                    (FuzzyMode) bus.getConfigManager()
                        .getSetting(Settings.FUZZY_MODE)))
                return true;
        }
        return importing && !configured;
    }

    private static JsonObject location(TileEntity tile, String kind, String name) {
        JsonObject row = new JsonObject();
        row.addProperty("kind", kind);
        row.addProperty("name", name);
        row.addProperty("dimension", tile.getWorldObj().provider.dimensionId);
        row.addProperty("location", tile.xCoord + ", " + tile.yCoord + ", " + tile.zCoord);
        return row;
    }

    private AeWebTransfers() {}
}
