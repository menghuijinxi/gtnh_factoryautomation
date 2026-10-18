package dev.gtnh.portprobe.machines;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidTankInfo;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebDeviceProvider;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebJson;
import dev.gtnh.portprobe.api.web.WebPlatform;
import dev.gtnh.portprobe.api.web.WebSearch;
import dev.gtnh.portprobe.api.web.WebUser;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.metatileentity.IMetricsExporter;
import gregtech.api.interfaces.tileentity.IGregTechDeviceInformation;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.interfaces.tileentity.IMachineProgress;

/** Optional GT adapter. No AE dependency, world scanning, chunk loading, or remote machine operations. */
public final class GregTechWebMachines implements WebDeviceProvider {

    public static final String TYPE = "gregtech:machine";
    private static final Pattern FORMATTING_CODES = Pattern.compile("(?i)§[0-9A-FK-OR]");
    private static final Map<String, Attachment> attachments = new LinkedHashMap<>();

    public static void register() {
        WebPlatform.register(new GregTechWebMachines());
    }

    public static void clear() {
        attachments.clear();
    }

    /** Called by physical attachments on the tick thread. The signature is safe without this mod on the client. */
    public static Object bridge(String operation, Object argument) {
        if (operation.equals("team")) return WebPlatform.team((UUID) argument);
        Object[] args = (Object[]) argument;
        String id = (String) args[0];
        if (operation.equals("detach")) {
            Attachment old = attachments.get(id);
            if (old != null && old.token.get() == args[1]) attachments.remove(id);
        } else if (operation.equals("attach")) {
            Attachment old = attachments.get(id);
            if (old != null && old.token.get() != args[5] && old.live()) id = UUID.randomUUID()
                .toString();
            attachments.put(id, new Attachment(id, args));
            return id;
        }
        return null;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public JsonObject schema() {
        JsonObject data = new JsonObject();
        data.addProperty("type", TYPE);
        data.addProperty("name", "机器信息");
        data.addProperty("readOnly", true);
        return data;
    }

    private static List<Attachment> visible(WebUser user) {
        attachments.values()
            .removeIf(a -> !a.live());
        List<Attachment> result = new ArrayList<>();
        for (Attachment a : attachments.values())
            if (a.enabled && WebPlatform.teamAccess(a.owner, a.team, user.uuid)) result.add(a);
        return result;
    }

    private static JsonObject descriptor(Attachment a) {
        IGregTechTileEntity tile = a.tile.get();
        JsonObject data = new JsonObject();
        data.addProperty("id", a.id);
        data.addProperty("type", TYPE);
        data.addProperty(
            "name",
            a.label.isEmpty() ? tile.getMetaTileEntity()
                .getMetaName() : a.label);
        data.addProperty("label", a.label);
        data.addProperty("location", tile.getXCoord() + ", " + tile.getYCoord() + ", " + tile.getZCoord());
        data.addProperty("dimension", tile.getWorld().provider.dimensionId);
        data.addProperty("teamOnly", true);
        data.addProperty("readOnly", true);
        return data;
    }

    @Override
    public JsonArray devices(WebUser user) {
        JsonArray rows = new JsonArray();
        for (Attachment a : visible(user)) {
            rows.add(descriptor(a));
        }
        return rows;
    }

    @Override
    public JsonObject overview(WebUser user, JsonObject parameters) {
        String query = WebJson.text(parameters, "q", "")
            .trim();
        String filter = WebJson.text(parameters, "filter", "all");
        int offset = WebJson.integer(parameters, "offset", 0, 0, 1000000);
        int limit = WebJson.integer(parameters, "limit", 24, 1, 48);
        JsonArray rows = new JsonArray();
        int total = 0;
        for (Attachment a : visible(user)) {
            IGregTechTileEntity tile = a.tile.get();
            String state = status(tile);
            if (!filter.equals("all") && !filter.equals(state)) continue;
            JsonObject row = descriptor(a);
            ItemStack stack = tile.getMetaTileEntity()
                .getStackForm(1);
            JsonObject display = stack == null ? null : WebCatalog.describe(stack, 1);
            if (!query.isEmpty() && !WebSearch.matches(
                row.get("name")
                    .getAsString() + " "
                    + row.get("location")
                        .getAsString(),
                query) && (display == null || !WebCatalog.matches(display, query))) continue;
            if (total++ < offset || rows.size() >= limit) continue;
            if (display != null) row.add("display", display);
            row.addProperty("status", state);
            progress(row, tile);
            row.addProperty("energy", Long.toString(Math.max(0, tile.getStoredEU())));
            row.addProperty("capacity", Long.toString(Math.max(0, tile.getEUCapacity())));
            rows.add(row);
        }
        JsonObject data = new JsonObject();
        data.add("machines", rows);
        data.addProperty("total", total);
        return data;
    }

    static String status(IGregTechTileEntity tile) {
        if (!(tile instanceof IMachineProgress)) return "unknown";
        IMachineProgress machine = (IMachineProgress) tile;
        if (machine.wasShutdown()) return "shutdown";
        if (!machine.isAllowedToWork()) return "disabled";
        return machine.isActive() ? "running" : "idle";
    }

    private static void progress(JsonObject row, IGregTechTileEntity tile) {
        if (!(tile instanceof IMachineProgress)) return;
        IMachineProgress machine = (IMachineProgress) tile;
        if (machine.getMaxProgress() <= 0) return;
        row.addProperty("progressTicks", Integer.toString(Math.max(0, machine.getProgress())));
        row.addProperty("durationTicks", Integer.toString(machine.getMaxProgress()));
    }

    @Override
    public JsonObject view(WebUser user, String id, String view, JsonObject parameters) throws Exception {
        Attachment selected = null;
        for (Attachment a : visible(user)) if (a.id.equals(id)) selected = a;
        if (selected == null) throw new WebFailure(403, "forbidden");
        if (!view.equals("state")) throw new WebFailure(404, "not_found");
        IGregTechTileEntity tile = selected.tile.get();
        IMetaTileEntity machine = tile.getMetaTileEntity();
        JsonObject data = descriptor(selected);
        ItemStack stack = machine.getStackForm(1);
        if (stack != null) data.add("display", WebCatalog.describe(stack, 1));
        data.addProperty("status", status(tile));
        progress(data, tile);
        data.addProperty("energy", Long.toString(Math.max(0, tile.getStoredEU())));
        data.addProperty("capacity", Long.toString(Math.max(0, tile.getEUCapacity())));
        data.addProperty("inputRate", Long.toString(Math.max(0, tile.getAverageElectricInput())));
        data.addProperty("outputRate", Long.toString(Math.max(0, tile.getAverageElectricOutput())));
        JsonArray info = new JsonArray();
        List<String> nativeInfo = new ArrayList<>();
        try {
            if (tile instanceof IMachineProgress && ((IMachineProgress) tile).wasShutdown()) {
                gregtech.api.util.shutdown.ShutDownReason reason = ((IMachineProgress) tile).getLastShutDownReason();
                if (reason != null) {
                    String text = plainText(reason.getDisplayString());
                    if (text != null && !text.trim()
                        .isEmpty()) data.addProperty("shutdownReason", text);
                }
            }
            if (machine instanceof IMetricsExporter) nativeInfo.addAll(((IMetricsExporter) machine).reportMetrics());
            else if (tile.isGivingInformation()) {
                java.util.Collections.addAll(nativeInfo, tile.getInfoData());
                tile.getExtraInfoData(nativeInfo);
            }
            for (String line : nativeInfo) {
                if (line == null || info.size() >= 64) continue;
                String text = plainText(IGregTechDeviceInformation.decode(line));
                if (text != null && !text.trim()
                    .isEmpty())
                    info.add(new com.google.gson.JsonPrimitive(text.substring(0, Math.min(2000, text.length()))));
            }
        } catch (RuntimeException unavailable) {
            data.addProperty("infoUnavailable", true);
        }
        data.add("info", info);
        JsonArray contents = new JsonArray();
        int slots = Math.min(256, tile.getSizeInventory());
        for (int slot = 0; slot < slots; slot++) {
            ItemStack item = tile.getStackInSlot(slot);
            if (item == null || item.stackSize <= 0) continue;
            JsonObject row = WebCatalog.describe(item, item.stackSize);
            row.addProperty("slot", slot + 1);
            contents.add(row);
        }
        data.add("items", contents);
        data.addProperty("inventoryTruncated", tile.getSizeInventory() > slots);
        JsonArray fluids = new JsonArray();
        FluidTankInfo[] tanks = machine.getTankInfo(ForgeDirection.UNKNOWN);
        if (tanks != null) for (int i = 0; i < tanks.length && i < 64; i++) {
            FluidTankInfo tank = tanks[i];
            if (tank == null || tank.fluid == null || tank.fluid.amount <= 0) continue;
            JsonObject row = WebCatalog.describe(tank.fluid, tank.fluid.amount);
            row.addProperty("tank", i + 1);
            row.addProperty("capacity", Integer.toString(tank.capacity));
            fluids.add(row);
        }
        data.add("fluids", fluids);
        return data;
    }

    private static String plainText(String text) {
        // EnumChatFormatting's stripping helper is @SideOnly(CLIENT) in Minecraft 1.7.10.
        return text == null ? null
            : FORMATTING_CODES.matcher(text)
                .replaceAll("");
    }

    @Override
    public JsonObject action(WebUser user, String device, String action, JsonObject input) throws Exception {
        throw new WebFailure(405, "method_not_allowed");
    }

    private static final class Attachment {

        final String id, team, label;
        final UUID owner;
        final WeakReference<IGregTechTileEntity> tile;
        final ForgeDirection side;
        final WeakReference<Object> token;
        final boolean enabled;

        Attachment(String id, Object[] args) {
            this.id = id;
            owner = (UUID) args[1];
            team = (String) args[2];
            tile = new WeakReference<>((IGregTechTileEntity) args[3]);
            side = (ForgeDirection) args[4];
            token = new WeakReference<>(args[5]);
            enabled = (Boolean) args[6];
            label = (String) args[7];
        }

        boolean live() {
            IGregTechTileEntity base = tile.get();
            if (base == null || token.get() == null
                || base.isDead()
                || base.getMetaTileEntity() == null
                || base.getWorld() == null
                || base.getWorld().isRemote) return false;
            if (!base.getWorld()
                .blockExists(base.getXCoord(), base.getYCoord(), base.getZCoord())) return false;
            if (base instanceof TileEntity && base.getWorld()
                .getTileEntity(base.getXCoord(), base.getYCoord(), base.getZCoord()) != base) return false;
            return base.getCoverAtSide(side) == token.get();
        }
    }
}
