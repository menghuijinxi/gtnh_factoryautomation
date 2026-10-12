package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Future;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.structure.IItemSource;

import appeng.api.AEApi;
import appeng.api.config.CraftingAllow;
import appeng.api.config.SecurityPermissions;
import appeng.api.features.IWirelessTermHandler;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.pathing.IPathingGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.helpers.WirelessTerminalGuiObject;
import appeng.util.item.AEItemStack;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;
import dev.gtnh.factoryautomation.upgrade.MaterialSimulation;

/** A single synthetic AE job prepares every exact shortage and returns the materials through the native CPU. */
public final class BlueprintCrafting {

    private static final Map<UUID, Batch> BATCHES = new HashMap<>();
    private static int ticks;

    private BlueprintCrafting() {}

    public static void start(EntityPlayerMP player, BlueprintPlan plan) {
        Batch existing = BATCHES.get(player.getUniqueID());
        if (existing != null && existing.active()) return;
        if (player.capabilities.isCreativeMode || plan.bill.sufficient()) return;
        NativePort port = NativePort.find(player);
        port.verifyNoActiveBatch();
        BATCHES.put(player.getUniqueID(), new Batch(plan.data.id, plan.data.name, plan.bill, port));
    }

    public static void snapshot(EntityPlayerMP player, String blueprint, NBTTagCompound summary) {
        Batch batch = BATCHES.get(player.getUniqueID());
        if (batch != null && batch.blueprint.equals(blueprint)) batch.write(summary);
        summary.setBoolean("craftBusy", batch != null && batch.active());
    }

    public static void tick() {
        if (++ticks % 10 != 0) return;
        for (Batch batch : BATCHES.values()) if (batch.active()) batch.tick();
    }

    public static void clear() {
        for (Batch batch : BATCHES.values()) batch.cancelCalculation();
        BATCHES.clear();
        ticks = 0;
    }

    interface Port {

        void validate();

        int shortage(Request request);

        boolean craftable(Request request);

        Future<ICraftingJob> begin(String name, List<ItemStack> materials);

        ICraftingLink submit(ICraftingJob job);
    }

    static final class Request {

        final ItemStack item;
        final int required;
        int amount;
        String state = "queued";
        String reason = "";

        Request(BlueprintBill.Entry entry) {
            item = entry.item.copy();
            required = entry.required;
            amount = Math.max(0, entry.required - entry.available);
        }
    }

    static final class Batch {

        final String blueprint;
        final List<Request> requests = new ArrayList<>();
        private final Port port;
        private final String name;
        private Future<ICraftingJob> future;
        private ICraftingJob job;
        private ICraftingLink link;
        private String state = "queued";
        private String paused = "";

        Batch(String blueprint, String name, BlueprintBill bill, Port port) {
            this.blueprint = blueprint;
            this.name = name;
            this.port = port;
            for (BlueprintBill.Entry entry : bill.entries)
                if (entry.required > entry.available) requests.add(new Request(entry));
        }

        boolean active() {
            return state.equals("queued") || state.equals("calculating")
                || state.equals("waiting_cpu")
                || state.equals("running");
        }

        void cancelCalculation() {
            if (future != null) future.cancel(true);
        }

        void tick() {
            if (link != null) {
                if (link.isDone() || link.isCanceled()) {
                    finish(link.isDone() ? "complete" : "failed", link.isDone() ? "" : "cancelled");
                    link = null;
                }
                return;
            }
            try {
                port.validate();
                paused = "";
            } catch (RuntimeException unavailable) {
                paused = reason(unavailable);
                return;
            }
            try {
                if (future == null) {
                    List<ItemStack> materials = new ArrayList<>();
                    boolean craftable = true;
                    for (Request request : requests) {
                        request.amount = port.shortage(request);
                        if (request.amount == 0) continue;
                        if (!port.craftable(request)) {
                            request.reason = "no_pattern";
                            craftable = false;
                        }
                        ItemStack item = request.item.copy();
                        item.stackSize = request.amount;
                        materials.add(item);
                    }
                    if (!craftable) {
                        finish("failed", "");
                        return;
                    }
                    if (materials.isEmpty()) {
                        finish("complete", "");
                        return;
                    }
                    future = port.begin(name, materials);
                    if (future == null) throw error("calculation");
                    finish("calculating", "");
                }
                if (!future.isDone()) return;
                if (job == null) job = future.get();
                if (job == null || !job.getErrorMessage()
                    .isEmpty()) throw error("calculation");
                if (job.isSimulation()) {
                    finish("failed", "ingredients");
                    return;
                }
                // Items may have arrived while calculation or CPU selection was pending. Recalculate that batch.
                for (Request request : requests) if (port.shortage(request) != request.amount) {
                    cancelCalculation();
                    future = null;
                    job = null;
                    finish("queued", "");
                    return;
                }
                link = port.submit(job);
                if (link == null) {
                    finish("waiting_cpu", "");
                    return;
                }
                finish("running", "");
            } catch (Exception failure) {
                FactoryAutomation.LOG.warn("Blueprint material crafting failed", failure);
                finish("failed", reason(failure));
            }
        }

        private void finish(String state, String reason) {
            this.state = state;
            for (Request request : requests) {
                request.state = request.amount == 0 ? "complete" : state;
                if (!reason.isEmpty()) request.reason = reason;
            }
            if (!active() || state.equals("running")) {
                future = null;
                job = null;
            }
        }

        void write(NBTTagCompound tag) {
            int complete = 0, running = 0, failed = 0, queued = 0;
            NBTTagList rows = new NBTTagList();
            for (Request request : requests) {
                if (request.state.equals("complete")) complete++;
                else if (request.state.equals("failed")) failed++;
                else if (request.state.equals("running")) running++;
                else queued++;
                NBTTagCompound row = new NBTTagCompound();
                row.setTag("item", BlueprintState.writeItem(request.item));
                row.setInteger("count", request.amount);
                row.setString("state", request.state);
                row.setString("reason", request.reason);
                rows.appendTag(row);
            }
            tag.setTag("craftRows", rows);
            tag.setInteger("craftComplete", complete);
            tag.setInteger("craftRunning", running);
            tag.setInteger("craftFailed", failed);
            tag.setInteger("craftQueued", queued);
            tag.setString("craftStatus", !paused.isEmpty() ? paused : state);
        }
    }

    private static final class NativePort implements Port {

        private final EntityPlayerMP player;
        private final ItemStack terminal;
        private final String encryptionKey;
        private final IGrid grid;

        private NativePort(EntityPlayerMP player, ItemStack terminal, IGrid grid) {
            this.player = player;
            this.terminal = terminal.copy();
            encryptionKey = AEApi.instance()
                .registries()
                .wireless()
                .getWirelessTerminalHandler(terminal)
                .getEncryptionKey(terminal);
            this.grid = grid;
        }

        static NativePort find(EntityPlayerMP player) {
            String failure = "terminal";
            for (ItemStack stack : carried(player)) {
                if (!AEApi.instance()
                    .registries()
                    .wireless()
                    .isWirelessTerminal(stack)) continue;
                try {
                    WirelessTerminalGuiObject host = host(player, stack);
                    NativePort port = new NativePort(player, stack, host.getGrid());
                    port.validate();
                    return port;
                } catch (RuntimeException unavailable) {
                    failure = reason(unavailable);
                }
            }
            throw error(failure);
        }

        private static List<ItemStack> carried(EntityPlayerMP player) {
            List<ItemStack> result = new ArrayList<>();
            for (ItemStack stack : player.inventory.mainInventory) if (stack != null) result.add(stack);
            for (ItemStack bag : ToolBagRuntime.carriedBags(player)) {
                ToolBagContents contents = ToolBagContents.read(bag);
                for (int i = 0; i < ToolBagContents.SIZE; i++) if (contents.get(i) != null) result.add(contents.get(i));
            }
            return result;
        }

        private static WirelessTerminalGuiObject host(EntityPlayerMP player, ItemStack stack) {
            IWirelessTermHandler handler = AEApi.instance()
                .registries()
                .wireless()
                .getWirelessTerminalHandler(stack);
            if (handler == null || !handler.hasPower(player, 1, stack)) throw error("terminal");
            return new WirelessTerminalGuiObject(handler, stack, player, player.worldObj, 0, 0, 0);
        }

        private WirelessTerminalGuiObject currentHost() {
            for (ItemStack stack : carried(player)) if (stack.getItem() == terminal.getItem()) {
                IWirelessTermHandler handler = AEApi.instance()
                    .registries()
                    .wireless()
                    .getWirelessTerminalHandler(stack);
                if (handler == null || !encryptionKey.equals(handler.getEncryptionKey(stack))) continue;
                WirelessTerminalGuiObject host = host(player, stack);
                if (host.getGrid() == grid && host.rangeCheck()) return host;
            }
            throw error("terminal");
        }

        @Override
        public void validate() {
            if (player.isDead || player.playerNetServerHandler == null
                || !player.playerNetServerHandler.netManager.isChannelOpen()) throw error("terminal");
            WirelessTerminalGuiObject host = currentHost();
            if (grid == null || host.getGridNode(ForgeDirection.UNKNOWN) == null
                || !((IEnergyGrid) grid.getCache(IEnergyGrid.class)).isNetworkPowered()
                || ((IPathingGrid) grid.getCache(IPathingGrid.class)).isNetworkBooting()) throw error("offline");
            ISecurityGrid security = grid.getCache(ISecurityGrid.class);
            if (!security.hasPermission(player, SecurityPermissions.CRAFT)
                || !security.hasPermission(player, SecurityPermissions.EXTRACT)) throw error("permission");
        }

        @Override
        public int shortage(Request request) {
            int available = BlueprintBill.amount(
                MaterialSimulation.query(
                    IItemSource.fromPlayer(player),
                    stack -> BlueprintState.matches(request.item, stack),
                    request.required),
                request.item);
            return Math.max(0, request.required - available);
        }

        @Override
        public boolean craftable(Request request) {
            ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
            return !crafting.getCraftingFor(AEItemStack.create(request.item), null, 0, player.worldObj)
                .isEmpty() || crafting.canEmitFor(AEItemStack.create(request.item));
        }

        void verifyNoActiveBatch() {
            ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
            for (ICraftingCPU cpu : crafting.getCpus())
                if (cpu.isBusy() && BlueprintBatchPattern.ownedBy(cpu.getFinalMultiOutput(), player.getUniqueID()))
                    throw error("active");
        }

        @Override
        @SuppressWarnings({ "rawtypes", "unchecked" })
        public Future<ICraftingJob> begin(String name, List<ItemStack> materials) {
            BlueprintBatchPattern pattern = new BlueprintBatchPattern(
                name,
                materials,
                player.getUniqueID()
                    .toString());
            return (Future) new BlueprintCraftingJob(
                player.worldObj,
                grid,
                new PlayerSource(player, currentHost()),
                pattern).schedule();
        }

        @Override
        public ICraftingLink submit(ICraftingJob job) {
            ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
            ICraftingCPU selected = null;
            for (ICraftingCPU cpu : crafting.getCpus())
                if (!cpu.isBusy() && cpu.getCraftingAllowMode() != CraftingAllow.ONLY_NONPLAYER
                    && cpu.getAvailableStorage() >= job.getByteTotal()
                    && job.supportsCPUCluster(cpu)
                    && (selected == null || cpu.getAvailableStorage() < selected.getAvailableStorage())) selected = cpu;
            if (selected == null) return null;
            ICraftingLink link = crafting
                .submitJob(job, null, selected, false, new PlayerSource(player, currentHost()), false);
            if (link == null) throw error("submit");
            return link;
        }
    }

    private static IllegalArgumentException error(String key) {
        return new IllegalArgumentException("factoryautomation.blueprint.craft_" + key);
    }

    private static String reason(Throwable failure) {
        String message = failure.getMessage();
        String prefix = "factoryautomation.blueprint.craft_";
        return message != null && message.startsWith(prefix) ? message.substring(prefix.length()) : "calculation";
    }
}
