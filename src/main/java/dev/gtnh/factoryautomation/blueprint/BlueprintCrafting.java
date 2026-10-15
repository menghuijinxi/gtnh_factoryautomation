package dev.gtnh.factoryautomation.blueprint;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Future;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.structure.IItemSource;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.config.SecurityPermissions;
import appeng.api.features.IWirelessTermHandler;
import appeng.api.implementations.guiobjects.IGuiItemObject;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.pathing.IPathingGrid;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.ITerminalHost;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.IConfigManager;
import appeng.container.ContainerOpenContext;
import appeng.container.PrimaryGui;
import appeng.container.implementations.ContainerCraftConfirm;
import appeng.container.interfaces.IInventorySlotAware;
import appeng.helpers.WirelessTerminalGuiObject;
import appeng.util.ConfigManager;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.gui.ContainerBlueprint;
import dev.gtnh.factoryautomation.item.HeldToolSession;
import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;
import dev.gtnh.factoryautomation.upgrade.MaterialSimulation;

/** Prepare one synthetic job, then let AE's native confirmation page review and submit it. */
public final class BlueprintCrafting {

    public static final int CONFIRM_GUI = 8;
    // Forge constructs the server container synchronously while openGui runs. Never retain a background queue.
    private static final Map<UUID, Opening> OPENING = new HashMap<>();

    private BlueprintCrafting() {}

    public static void start(EntityPlayerMP player, BlueprintPlan plan) {
        if (player.capabilities.isCreativeMode || plan.bill.sufficient()) return;
        NativePort port = NativePort.find(player);
        Review review = new Review(plan.data.name, plan.bill, port);
        Future<ICraftingJob> future = review.prepare();
        if (future == null) return;
        Opening opening = new Opening(plan, review, port, future);
        OPENING.put(player.getUniqueID(), opening);
        try {
            player.openGui(
                FactoryAutomation.instance,
                CONFIRM_GUI,
                player.worldObj,
                plan.origin.x,
                plan.origin.y,
                plan.origin.z);
        } finally {
            OPENING.remove(player.getUniqueID());
            if (!(player.openContainer instanceof Confirmation c) || c.opening != opening) future.cancel(true);
        }
    }

    public static Object createConfirmation(EntityPlayerMP player) {
        Opening opening = OPENING.get(player.getUniqueID());
        if (opening == null || !BlueprintTool.isTool(player.getHeldItem())) return null;
        return new Confirmation(player, opening);
    }

    interface Port {

        void validate();

        int shortage(Request request);

        Future<ICraftingJob> begin(String name, List<ItemStack> materials);
    }

    static final class Request {

        final ItemStack item;
        final int required;
        int amount;

        Request(BlueprintBill.Entry entry) {
            item = entry.item.copy();
            required = entry.required;
        }
    }

    static final class Review {

        final List<Request> requests = new ArrayList<>();
        private final Port port;
        private final String name;

        Review(String name, BlueprintBill bill, Port port) {
            this.name = name;
            this.port = port;
            for (BlueprintBill.Entry entry : bill.entries) requests.add(new Request(entry));
        }

        Future<ICraftingJob> prepare() {
            port.validate();
            List<ItemStack> materials = new ArrayList<>();
            for (Request request : requests) {
                request.amount = port.shortage(request);
                if (request.amount == 0) continue;
                ItemStack item = request.item.copy();
                item.stackSize = request.amount;
                materials.add(item);
            }
            // Missing recipes and ingredients belong in AE's simulation result, including its missing-items view.
            return materials.isEmpty() ? null : port.begin(name, materials);
        }

        void validateConfirmation() {
            port.validate();
            for (Request request : requests) if (port.shortage(request) != request.amount) throw error("changed");
        }
    }

    private static final class Opening {

        final BlueprintPlan plan;
        final Review review;
        final NativePort port;
        final Future<ICraftingJob> future;

        Opening(BlueprintPlan plan, Review review, NativePort port, Future<ICraftingJob> future) {
            this.plan = plan;
            this.review = review;
            this.port = port;
            this.future = future;
        }
    }

    private static final class Confirmation extends ContainerCraftConfirm {

        private final Opening opening;
        private final EntityPlayerMP player;
        private final Host host;

        Confirmation(EntityPlayerMP player, Opening opening) {
            super(player.inventory, new Host(player, opening.port));
            this.player = player;
            this.opening = opening;
            host = (Host) getTarget();
            ContainerOpenContext context = new ContainerOpenContext(host);
            context.setWorld(player.worldObj);
            context.setSide(ForgeDirection.UNKNOWN);
            setOpenContext(context);
            setPrimaryGui(
                new PrimaryGui(null, new ItemStack(FactoryAutomation.blueprintTool), null, ForgeDirection.UNKNOWN) {

                    @Override
                    public void open(EntityPlayer target) {
                        if (!host.validTool()) {
                            target.closeScreen();
                            return;
                        }
                        BlueprintPlan plan = opening.plan;
                        target.openGui(
                            FactoryAutomation.instance,
                            6,
                            target.worldObj,
                            plan.origin.x,
                            plan.origin.y,
                            plan.origin.z);
                        if (target.openContainer instanceof ContainerBlueprint blueprint) {
                            blueprint.lockProjectionRotation(plan.rotation);
                            blueprint.restoreSelection(plan.selection);
                        }
                    }
                });
            setJob(opening.future);
            setItemToCraft(opening.port.output);
            setAutoStart(false);
            setAutoStartAndFollow(false);
        }

        @Override
        public boolean canInteractWith(EntityPlayer player) {
            return host.validTool() && super.canInteractWith(player);
        }

        @Override
        public IGrid getGrid() {
            return super.getGrid() == null ? null : opening.port.confirmationGrid;
        }

        @Override
        public void startJob(boolean followCraft) {
            if (player.openContainer != this || !canInteractWith(player)) return;
            try {
                opening.review.validateConfirmation();
                // Only AE's explicit Start button reaches this call. AE chooses and validates the selected CPU.
                super.startJob(followCraft);
            } catch (RuntimeException failure) {
                String key = "factoryautomation.blueprint.craft_" + reason(failure);
                player.addChatMessage(new ChatComponentTranslation(key));
                setErrorMessage(StatCollector.translateToLocal(key));
                if (reason(failure).equals("changed")) switchToOriginalGUI();
            }
        }

        @Override
        public void optimizePatterns() {
            // This private preparation pattern is not installed in an interface and cannot be edited there.
        }
    }

    /** GUI anchor is the blueprint; the carried terminal supplies its network and power without moving either item. */
    public static final class Host
        implements ITerminalHost, IGuiItemObject, IInventorySlotAware, IActionHost, IEnergySource {

        private final EntityPlayer player;
        private final NativePort port;
        private final ItemStack tool;
        private final HeldToolSession session;
        private final int slot;
        private final int dimension;
        private final IConfigManager config = new ConfigManager((manager, setting, value) -> {});

        public Host(EntityPlayer player) {
            this(player, null);
        }

        private Host(EntityPlayer player, NativePort port) {
            this.player = player;
            this.port = port;
            tool = player.getHeldItem()
                .copy();
            slot = player.inventory.currentItem;
            dimension = player.dimension;
            session = new HeldToolSession(player.getHeldItem(), slot);
        }

        boolean validTool() {
            return !player.isDead && player.dimension == dimension
                && BlueprintTool.isTool(player.getHeldItem())
                && session.matches(player.getHeldItem(), player.inventory.currentItem);
        }

        @Override
        public ItemStack getItemStack() {
            return tool;
        }

        @Override
        public int getInventorySlot() {
            return slot;
        }

        @Override
        public IConfigManager getConfigManager() {
            return config;
        }

        @Override
        public IGridNode getGridNode(ForgeDirection direction) {
            return getActionableNode();
        }

        @Override
        public appeng.api.util.AECableType getCableConnectionType(ForgeDirection direction) {
            return appeng.api.util.AECableType.NONE;
        }

        @Override
        public void securityBreak() {}

        @Override
        public IGridNode getActionableNode() {
            if (port == null || !validTool()) return null;
            try {
                port.validate();
                return port.currentHost()
                    .getActionableNode();
            } catch (RuntimeException unavailable) {
                return null;
            }
        }

        @Override
        public IMEMonitor<?> getMEMonitor(IAEStackType<?> type) {
            return port == null ? null
                : port.currentHost()
                    .getMEMonitor(type);
        }

        @Override
        public double extractAEPower(double amount, Actionable mode, PowerMultiplier multiplier) {
            if (port == null) return 0;
            try {
                return port.currentHost()
                    .extractAEPower(amount, mode, multiplier);
            } catch (RuntimeException unavailable) {
                return 0;
            }
        }
    }

    private static final class NativePort implements Port {

        private final EntityPlayerMP player;
        private final ItemStack terminal;
        private final String encryptionKey;
        private final IGrid grid;
        private final IGrid confirmationGrid;
        private IAEItemStack output;

        private NativePort(EntityPlayerMP player, ItemStack terminal, IGrid grid) {
            this.player = player;
            this.terminal = terminal.copy();
            encryptionKey = AEApi.instance()
                .registries()
                .wireless()
                .getWirelessTerminalHandler(terminal)
                .getEncryptionKey(terminal);
            this.grid = grid;
            // The native confirmation page exposes pattern optimization only for installed patterns.
            // Keep all native caches/CPU selection, but hide that action for this private preparation job.
            confirmationGrid = grid == null ? null
                : (IGrid) Proxy.newProxyInstance(
                    IGrid.class.getClassLoader(),
                    new Class<?>[] { IGrid.class },
                    (proxy, method, args) -> {
                        if (method.getName()
                            .equals("getMachines") && args[0] == appeng.tile.misc.TilePatternOptimizationMatrix.class)
                            return grid.getMachines(Host.class);
                        try {
                            return method.invoke(grid, args);
                        } catch (InvocationTargetException failure) {
                            throw failure.getCause();
                        }
                    });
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

        private IAEItemStack activeReceipt() {
            ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
            for (ICraftingCPU cpu : crafting.getCpus()) if (cpu.isBusy() && cpu.isCraftingLinkStandalone()
                && BlueprintBatchPattern.ownedBy(cpu.getFinalMultiOutput(), player.getUniqueID()))
                return ((IAEItemStack) cpu.getFinalMultiOutput()).copy()
                    .setStackSize(1);
            return null;
        }

        @Override
        @SuppressWarnings({ "rawtypes", "unchecked" })
        public Future<ICraftingJob> begin(String name, List<ItemStack> materials) {
            BlueprintBatchPattern pattern = new BlueprintBatchPattern(
                name,
                materials,
                player.getUniqueID()
                    .toString(),
                activeReceipt());
            output = pattern.getOutputs()[0].copy();
            return (Future) BlueprintCraftingJob
                .create(player.worldObj, grid, new PlayerSource(player, currentHost()), pattern)
                .schedule();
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
