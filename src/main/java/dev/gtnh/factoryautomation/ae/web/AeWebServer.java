package dev.gtnh.factoryautomation.ae.web;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldServer;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.pathing.IPathingGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.me.cache.SecurityCache;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebDeviceProvider;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebJson;
import dev.gtnh.portprobe.api.web.WebPlatform;
import dev.gtnh.portprobe.api.web.WebPlayers;
import dev.gtnh.portprobe.api.web.WebUser;

/** Loaded through WebContent only on a server that has the shared web mod. */
public final class AeWebServer implements WebDeviceProvider {

    static final Map<String, TileWebInterface> tiles = new LinkedHashMap<>();
    private static final Map<ICraftingCPU, String> cpuIds = new java.util.WeakHashMap<>();
    private static final AeWebServer INSTANCE = new AeWebServer();
    private static boolean registered;
    private static final Map<String, String> reported = new LinkedHashMap<>();
    private static final Map<String, Long> failures = new LinkedHashMap<>();

    public static Object bridge(String operation, TileWebInterface tile, Object argument) {
        switch (operation) {
            case "init":
                if (!registered) {
                    WebPlatform.register(INSTANCE);
                    FMLCommonHandler.instance()
                        .bus()
                        .register(INSTANCE);
                    registered = true;
                    FactoryAutomation.LOG.info("AE web device provider registered");
                }
                return null;
            case "team":
                return WebPlatform.team((UUID) argument);
            case "attach":
            case "changed":
                TileWebInterface old = tiles.get(tile.id.toString());
                if (old != null && old != tile && !old.isInvalid()) {
                    tile.id = UUID.randomUUID();
                    tile.markDirty();
                }
                tiles.put(tile.id.toString(), tile);
                if (old != tile) FactoryAutomation.LOG.info(
                    "AE web interface registered: {} in dimension {} at {}, {}, {}; bound player {}",
                    tile.id,
                    tile.getWorldObj().provider.dimensionId,
                    tile.xCoord,
                    tile.yCoord,
                    tile.zCoord,
                    tile.owner);
                return null;
            case "detach":
                tiles.remove(tile.id.toString(), tile);
                reported.remove(tile.id.toString());
                failures.remove(tile.id.toString());
                return null;
            case "start":
                tiles.clear();
                reported.clear();
                failures.clear();
                cpuIds.clear();
                AeWebInventory.clear();
                AeWebPatterns.clear();
                if (cpw.mods.fml.common.Loader.isModLoaded("ae2fc")) AeWebRequesters.clear();
                AeWebOrders.start();
                return null;
            case "stop":
                tiles.clear();
                reported.clear();
                failures.clear();
                cpuIds.clear();
                AeWebInventory.clear();
                AeWebPatterns.clear();
                if (cpw.mods.fml.common.Loader.isModLoaded("ae2fc")) AeWebRequesters.clear();
                AeWebOrders.clear();
                return null;
            default:
                return null;
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            AeWebOrders.tick();
            AeWebInventory.expire();
        }
    }

    @Override
    public String type() {
        return "factoryautomation:ae";
    }

    @Override
    public JsonObject schema() {
        JsonObject row = new JsonObject();
        row.addProperty("type", type());
        row.addProperty("name", "AE 网络");
        row.addProperty("version", 1);
        row.addProperty("frontend", "ae");
        return row;
    }

    static TileWebInterface require(WebUser user, String id, SecurityPermissions permission) {
        TileWebInterface tile = tiles.get(id);
        if (tile == null || !allowed(tile, user, permission)) throw new WebFailure(403, "forbidden");
        return tile;
    }

    static boolean allowed(TileWebInterface tile, WebUser user, SecurityPermissions permission) {
        return access(tile, user, permission) == Access.READY;
    }

    enum Access {

        READY("可以访问"),
        UNLOADED("接口已卸载或不在当前世界中，请保持所在区块加载"),
        DISABLED("接口的网页访问开关已关闭"),
        UNBOUND("接口尚未绑定放置玩家，请重新放置"),
        TEAM_DENIED("当前玩家与接口绑定的团队不一致；若已更换团队，在游戏中关闭再开启团队限制以重新绑定"),
        NODE_UNAVAILABLE("接口的 AE 节点尚未就绪"),
        GRID_UNAVAILABLE("AE 网络暂时不可用"),
        NETWORK_BOOTING("AE 网络正在启动，请稍后刷新"),
        NO_POWER("接口所在 AE 网络没有供电"),
        NO_CHANNEL("此接口未取得频道，请检查连接线缆及到控制器的路径"),
        INACTIVE("接口的 AE 节点未激活"),
        SECURITY_UNREADABLE("无法读取 AE 安全状态，请查看服务器 FactoryAutomation 日志"),
        SECURITY_STARTING("AE 安全终端正在初始化，请稍后刷新"),
        SECURITY_CONFLICT("同一 AE 网络存在多个安全终端，权限状态冲突"),
        SECURITY_DISABLED("AE 安全终端未启用或未激活"),
        READ_DENIED("绑定的游戏身份没有此 AE 网络的读取（EXTRACT）权限"),
        OPERATION_DENIED("当前游戏身份没有此操作所需的 AE 权限"),
        CHECK_FAILED("读取接口状态时发生异常，请查看服务器 FactoryAutomation 日志");

        final String message;

        Access(String message) {
            this.message = message;
        }
    }

    static Access access(TileWebInterface tile, WebUser user, SecurityPermissions permission) {
        try {
            if (tile == null || tile.isInvalid()
                || tile.getWorldObj() == null
                || tile.getWorldObj()
                    .getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) != tile)
                return Access.UNLOADED;
            if (!tile.enabled) return Access.DISABLED;
            if (tile.owner == null) return Access.UNBOUND;
            if (tile.teamOnly && !WebPlatform.teamAccess(tile.owner, tile.team, user.uuid)) return Access.TEAM_DENIED;
            IGridNode node = tile.getActionableNode();
            if (node == null) return Access.NODE_UNAVAILABLE;
            IGrid grid = tile.getProxy()
                .getGrid();
            if (grid == null) return Access.GRID_UNAVAILABLE;
            IPathingGrid pathing = grid.getCache(IPathingGrid.class);
            if (pathing == null) return Access.GRID_UNAVAILABLE;
            if (pathing.isNetworkBooting()) return Access.NETWORK_BOOTING;
            if (!node.isActive()) {
                IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
                if (energy == null) return Access.GRID_UNAVAILABLE;
                if (!energy.isNetworkPowered()) return Access.NO_POWER;
                if (!node.meetsChannelRequirements()) return Access.NO_CHANNEL;
                return Access.INACTIVE;
            }
            return gridAccess(grid, (WorldServer) tile.getWorldObj(), user, permission);
        } catch (Exception | LinkageError unavailable) {
            if (tile != null && tile.id != null) {
                String id = tile.id.toString();
                long now = System.currentTimeMillis();
                if (now - failures.getOrDefault(id, 0L) >= 60000) {
                    failures.put(id, now);
                    FactoryAutomation.LOG.warn("AE web access check failed for interface " + id, unavailable);
                }
            }
            return Access.CHECK_FAILED;
        }
    }

    static Access gridAccess(IGrid grid, WorldServer world, WebUser user, SecurityPermissions permission) {
        IPathingGrid pathing = grid.getCache(IPathingGrid.class);
        IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
        if (pathing == null || energy == null) return Access.GRID_UNAVAILABLE;
        if (pathing.isNetworkBooting()) return Access.NETWORK_BOOTING;
        if (!energy.isNetworkPowered()) return Access.NO_POWER;
        ISecurityGrid security = grid.getCache(ISecurityGrid.class);
        if (security == null) return Access.SECURITY_UNREADABLE;
        // AE returns true during its security startup and when two providers conflict. Fail closed there.
        if (security instanceof SecurityCache) {
            Object ticks = WebCatalog.field(security, "startupTicks"),
                providers = WebCatalog.field(security, "securityProvider");
            if (!(ticks instanceof Integer) || !(providers instanceof List)) return Access.SECURITY_UNREADABLE;
            if ((Integer) ticks < 20) return Access.SECURITY_STARTING;
            if (((List<?>) providers).size() > 1) return Access.SECURITY_CONFLICT;
            if (!((List<?>) providers).isEmpty() && !security.isAvailable()) return Access.SECURITY_DISABLED;
        } else if (!security.isAvailable()) return Access.SECURITY_DISABLED;
        EntityPlayerMP player = WebPlayers.player(user, world);
        if (!security.hasPermission(player, SecurityPermissions.EXTRACT)) return Access.READ_DENIED;
        return security.hasPermission(player, permission) ? Access.READY : Access.OPERATION_DENIED;
    }

    @Override
    public JsonArray diagnostics(WebUser user) {
        JsonArray list = new JsonArray();
        for (TileWebInterface tile : tiles.values()) {
            // Team membership does not disclose someone else's denied network, even to an operator.
            if (!user.uuid.equals(tile.owner)) continue;
            Access status = access(tile, user, SecurityPermissions.EXTRACT);
            String code = status.name()
                .toLowerCase(java.util.Locale.ROOT);
            String previous = reported.put(tile.id.toString(), code);
            if (!code.equals(previous)) FactoryAutomation.LOG
                .info("AE web access for bound player {} at interface {}: {}", user.uuid, tile.id, code);
            if (status == Access.READY) continue;
            JsonObject row = new JsonObject();
            row.addProperty("name", tile.label);
            row.addProperty("location", tile.xCoord + ", " + tile.yCoord + ", " + tile.zCoord);
            row.addProperty("dimension", tile.getWorldObj() == null ? 0 : tile.getWorldObj().provider.dimensionId);
            row.addProperty("status", code);
            row.addProperty("message", status.message);
            list.add(row);
            if (list.size() >= 256) break;
        }
        return list;
    }

    static PlayerSource source(WebUser user, TileWebInterface tile) {
        return new PlayerSource(WebPlayers.player(user, (WorldServer) tile.getWorldObj()), tile);
    }

    static ICraftingGrid crafting(TileWebInterface tile) throws Exception {
        return tile.getProxy()
            .getCrafting();
    }

    static String cpuId(ICraftingCPU cpu) {
        return cpuIds.computeIfAbsent(
            cpu,
            x -> UUID.randomUUID()
                .toString());
    }

    static ICraftingCPU cpu(TileWebInterface tile, String id) throws Exception {
        for (ICraftingCPU cpu : crafting(tile).getCpus()) if (cpuId(cpu).equals(id)) return cpu;
        throw new WebFailure(404, "cpu_unavailable");
    }

    static JsonObject describe(IAEStack<?> stack, long count) {
        return AeWebResources.describe(stack, count);
    }

    @Override
    public JsonArray devices(WebUser user) {
        JsonArray list = new JsonArray();
        Map<IGrid, Boolean> seen = new IdentityHashMap<>();
        for (TileWebInterface tile : tiles.values()) if (allowed(tile, user, SecurityPermissions.EXTRACT)) {
            try {
                IGrid grid = tile.getProxy()
                    .getGrid();
                if (seen.put(grid, true) != null) continue;
                JsonObject row = new JsonObject();
                row.addProperty("id", tile.id.toString());
                row.addProperty("type", type());
                row.addProperty("name", tile.label);
                row.addProperty("dimension", tile.getWorldObj().provider.dimensionId);
                row.addProperty("location", tile.xCoord + ", " + tile.yCoord + ", " + tile.zCoord);
                row.addProperty("teamOnly", tile.teamOnly);
                row.addProperty("canCraft", allowed(tile, user, SecurityPermissions.CRAFT));
                row.addProperty("canEdit", allowed(tile, user, SecurityPermissions.BUILD));
                list.add(row);
            } catch (Exception ignored) { /* A grid can disappear during a split. */ }
        }
        return list;
    }

    @Override
    public JsonObject view(WebUser user, String device, String view, JsonObject parameters) throws Exception {
        TileWebInterface tile = require(user, device, SecurityPermissions.EXTRACT);
        switch (view) {
            case "inventory":
                if ("1".equals(WebJson.text(parameters, "sync", "")))
                    return AeWebInventory.sync(tile, user.uuid, parameters);
                return inventory(tile, parameters);
            case "tasks":
                return AeWebOrders.tasks(user, tile, parameters);
            case "plan":
                return AeWebOrders.plan(user, tile, parameters);
            case "chain":
                return AeWebChain.view(user, tile, parameters);
            case "transfers":
                return AeWebTransfers.view(user, tile, parameters);
            case "interfaces":
                return AeWebPatterns.interfaces(tile, parameters);
            case "requesters":
                if (!cpw.mods.fml.common.Loader.isModLoaded("ae2fc"))
                    throw new WebFailure(409, "requester_unsupported");
                return AeWebRequesters.view(tile, parameters);
            case "pattern":
                return AeWebPatterns.pattern(tile, parameters);
            default:
                throw new WebFailure(404, "not_found");
        }
    }

    @Override
    public JsonObject action(WebUser user, String device, String action, JsonObject input) throws Exception {
        TileWebInterface tile = require(
            user,
            device,
            action.equals("encode") || action.equals("pattern-preview")
                || action.equals("recipe-encode")
                || action.equals("requester-update")
                || action.equals("pattern-amount") ? SecurityPermissions.BUILD : SecurityPermissions.CRAFT);
        switch (action) {
            case "plan":
                return AeWebOrders.begin(user, tile, input);
            case "submit":
                return AeWebOrders.submit(user, tile, input);
            case "cancel":
            case "pause":
                return AeWebOrders.control(user, tile, action, input);
            case "encode":
                return AeWebPatterns.encode(user, tile, input);
            case "pattern-amount":
                return AeWebPatterns.resize(user, tile, input);
            case "requester-update":
                require(user, device, SecurityPermissions.CRAFT);
                if (!cpw.mods.fml.common.Loader.isModLoaded("ae2fc"))
                    throw new WebFailure(409, "requester_unsupported");
                return AeWebRequesters.update(tile, input);
            case "recipe-encode":
                return AeWebAutoPattern.install(user, tile, input);
            case "pattern-preview":
                return AeWebPatterns.preview(tile, input);
            default:
                throw new WebFailure(404, "not_found");
        }
    }

    private static JsonObject inventory(TileWebInterface tile, JsonObject parameters) throws Exception {
        String query = WebJson.text(parameters, "q", "");
        int offset = WebJson.integer(parameters, "offset", 0, 0, 100000);
        String filter = WebJson.text(parameters, "filter", "all");
        int limit = WebJson.integer(parameters, "limit", 80, 1, 160);
        List<IAEStack<?>> storage = new ArrayList<>();
        for (appeng.api.storage.data.IAEStackType<?> type : appeng.api.storage.data.AEStackTypeRegistry.getAllTypes())
            collectStorage(
                tile.getProxy()
                    .getStorage()
                    .getMEMonitor(type),
                storage);
        List<JsonObject> found = new ArrayList<>();
        long types = 0;
        for (IAEStack<?> stack : storage) {
            types++;
            if ((filter.equals("stored") && stack.getStackSize() == 0)
                || (filter.equals("craftable") && !stack.isCraftable())) continue;
            JsonObject row = describe(stack, stack.getStackSize());
            row.addProperty("craftable", stack.isCraftable());
            if (WebCatalog.matches(row, query)) found.add(row);
        }
        String sort = WebJson.text(parameters, "sort", "name");
        found.sort(
            sort.equals("count") ? Comparator.comparingLong(
                (JsonObject o) -> Long.parseLong(
                    o.get("count")
                        .getAsString()))
                .reversed()
                : Comparator.comparing(
                    o -> o.get("name")
                        .getAsString()));
        JsonArray items = new JsonArray();
        for (int i = offset; i < Math.min(found.size(), offset + limit); i++) items.add(found.get(i));
        JsonObject result = new JsonObject();
        result.add("items", items);
        result.addProperty("total", found.size());
        result.addProperty("types", types);
        return result;
    }

    @SuppressWarnings("unchecked")
    static <T extends IAEStack<T>> void collectStorage(appeng.api.storage.IMEMonitor<T> monitor,
        List<IAEStack<?>> out) {
        if (monitor == null) return;
        // Use native storage-bus routing and recursion guards, including exposed subnets.
        // A handler may return a different network list from the one supplied to it.
        IItemList<T> available = monitor.getAvailableItems(
            (IItemList<T>) monitor.getStackType()
                .createList(),
            appeng.util.IterationCounter.fetchNewId());
        for (T stack : available) out.add(stack);
    }

    static JsonArray cpuRows(TileWebInterface tile) throws Exception {
        return cpuRows(tile, null);
    }

    static JsonArray cpuRows(TileWebInterface tile, ICraftingJob<?> job) throws Exception {
        JsonArray out = new JsonArray();
        for (ICraftingCPU cpu : crafting(tile).getCpus()) {
            JsonObject row = new JsonObject();
            row.addProperty("id", cpuId(cpu));
            row.addProperty(
                "name",
                cpu.getName()
                    .isEmpty() ? "CPU " + (out.size() + 1) : cpu.getName());
            row.addProperty("busy", cpu.isBusy());
            row.addProperty("bytes", Long.toString(cpu.getAvailableStorage()));
            row.addProperty("usedBytes", Long.toString(cpu.getUsedStorage()));
            row.addProperty("coprocessors", cpu.getCoProcessors());
            row.addProperty(
                "playerAllowed",
                cpu.getCraftingAllowMode() != appeng.api.config.CraftingAllow.ONLY_NONPLAYER);
            if (job != null) {
                boolean eligible = AeWebOrders.canSubmit(job, cpu);
                row.addProperty("eligible", eligible);
                row.addProperty("mergeable", eligible && cpu.isBusy());
                if (eligible && cpu.isBusy()) row.addProperty(
                    "craftingId",
                    ((appeng.me.cluster.implementations.CraftingCPUCluster) cpu).getLastCraftingLink()
                        .getCraftingID());
            }
            out.add(row);
        }
        return out;
    }
}
