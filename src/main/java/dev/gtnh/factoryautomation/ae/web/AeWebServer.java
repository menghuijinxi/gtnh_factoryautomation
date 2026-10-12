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
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.pathing.IPathingGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.me.cache.SecurityCache;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebDeviceProvider;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebJson;
import dev.gtnh.portprobe.api.web.WebPlatform;
import dev.gtnh.portprobe.api.web.WebPlayers;
import dev.gtnh.portprobe.api.web.WebResources;
import dev.gtnh.portprobe.api.web.WebSearch;
import dev.gtnh.portprobe.api.web.WebUser;

/** Loaded through WebContent only on a server that has the shared web mod. */
public final class AeWebServer implements WebDeviceProvider {

    static final Map<String, TileWebInterface> tiles = new LinkedHashMap<>();
    private static final Map<ICraftingCPU, String> cpuIds = new java.util.WeakHashMap<>();
    private static final AeWebServer INSTANCE = new AeWebServer();
    private static boolean registered;

    public static Object bridge(String operation, TileWebInterface tile, Object argument) {
        switch (operation) {
            case "init":
                if (!registered) {
                    WebPlatform.register(INSTANCE);
                    FMLCommonHandler.instance()
                        .bus()
                        .register(INSTANCE);
                    registered = true;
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
                return null;
            case "detach":
                tiles.remove(tile.id.toString(), tile);
                return null;
            case "start":
                tiles.clear();
                cpuIds.clear();
                AeWebPatterns.clear();
                AeWebOrders.start();
                return null;
            case "stop":
                tiles.clear();
                cpuIds.clear();
                AeWebPatterns.clear();
                AeWebOrders.clear();
                return null;
            default:
                return null;
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) AeWebOrders.tick();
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
        try {
            if (tile == null || tile.isInvalid()
                || tile.getWorldObj() == null
                || !tile.enabled
                || tile.owner == null
                || tile.getWorldObj()
                    .getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) != tile
                || (tile.teamOnly && !WebPlatform.teamAccess(tile.owner, tile.team, user.uuid))
                || tile.getActionableNode() == null
                || !tile.getActionableNode()
                    .isActive())
                return false;
            IGrid grid = tile.getProxy()
                .getGrid();
            if (((IPathingGrid) grid.getCache(IPathingGrid.class)).isNetworkBooting()) return false;
            ISecurityGrid security = grid.getCache(ISecurityGrid.class);
            // AE returns true during its security startup and when two providers conflict. Fail closed there.
            if (security instanceof SecurityCache) {
                Object ticks = WebCatalog.field(security, "startupTicks"),
                    providers = WebCatalog.field(security, "securityProvider");
                if (!(ticks instanceof Integer) || (Integer) ticks < 20
                    || !(providers instanceof List)
                    || ((List<?>) providers).size() > 1
                    || (!((List<?>) providers).isEmpty() && !security.isAvailable())) return false;
            } else if (!security.isAvailable()) return false;
            EntityPlayerMP player = WebPlayers.player(user, (WorldServer) tile.getWorldObj());
            return security.hasPermission(player, SecurityPermissions.EXTRACT)
                && security.hasPermission(player, permission);
        } catch (Exception unavailable) {
            return false;
        }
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
        if (stack instanceof IAEItemStack) return WebCatalog.describe(((IAEItemStack) stack).getItemStack(), count);
        JsonObject row = new JsonObject();
        row.addProperty("count", Long.toString(count));
        row.addProperty("fluid", true);
        if (stack instanceof IAEFluidStack) {
            IAEFluidStack fluid = (IAEFluidStack) stack;
            row.addProperty(
                "name",
                fluid.getFluidStack()
                    .getLocalizedName());
            row.addProperty(
                "key",
                "fluid:" + fluid.getFluid()
                    .getName());
        } else {
            row.addProperty("name", "不支持的资源类型");
            row.addProperty("key", "unsupported");
        }
        return row;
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
                return inventory(tile, parameters);
            case "tasks":
                return AeWebOrders.tasks(user, tile, parameters);
            case "plan":
                return AeWebOrders.plan(user, tile, parameters);
            case "chain":
                return AeWebChain.view(user, tile, parameters);
            case "interfaces":
                return AeWebPatterns.interfaces(tile, parameters);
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
            action.equals("encode") || action.equals("pattern-preview") ? SecurityPermissions.BUILD
                : SecurityPermissions.CRAFT);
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
        IItemList<IAEItemStack> storage = tile.getProxy()
            .getStorage()
            .getItemInventory()
            .getStorageList();
        List<JsonObject> found = new ArrayList<>();
        long types = 0;
        for (IAEItemStack stack : storage) {
            types++;
            if ((filter.equals("stored") && stack.getStackSize() == 0)
                || (filter.equals("craftable") && !stack.isCraftable())) continue;
            JsonObject row = describe(stack, stack.getStackSize());
            row.addProperty("craftable", stack.isCraftable());
            if (WebSearch.matches(
                row.get("search")
                    .getAsString(),
                query)) found.add(row);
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
        result.addProperty("resourcesReady", WebResources.ready());
        return result;
    }

    static JsonArray cpuRows(TileWebInterface tile) throws Exception {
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
            row.addProperty("coprocessors", cpu.getCoProcessors());
            row.addProperty(
                "playerAllowed",
                cpu.getCraftingAllowMode() != appeng.api.config.CraftingAllow.ONLY_NONPLAYER);
            out.add(row);
        }
        return out;
    }
}
