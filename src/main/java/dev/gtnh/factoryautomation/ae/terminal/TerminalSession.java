package dev.gtnh.factoryautomation.ae.terminal;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.parts.IPatternTerminal;
import appeng.api.parts.IPatternTerminalEx;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.util.IInterfaceViewable;
import appeng.container.AEBaseContainer;
import appeng.container.implementations.ContainerCraftConfirm;
import appeng.container.implementations.ContainerInterfaceTerminal;
import appeng.container.implementations.ContainerMEMonitorable;
import appeng.container.implementations.ContainerPatternTerm;
import appeng.container.implementations.ContainerPatternTermEx;
import appeng.container.sync.ActionHandler;
import appeng.container.sync.StreamCodec;
import appeng.container.sync.StreamCodecs;
import appeng.container.sync.SyncCodecs;
import appeng.container.sync.SyncRegistrar;
import appeng.container.sync.handlers.ObjectSyncHandler;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketInterfaceTerminalUpdate;
import appeng.tile.inventory.IAEStackInventory;
import appeng.util.Platform;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.ae.pattern.AutoPatternService;
import dev.gtnh.factoryautomation.ae.pattern.PatternEditing;
import dev.gtnh.factoryautomation.ae.pattern.PatternRecipe;

/** All requests run through AE's container-scoped main-thread action channel. No HTTP server is required. */
public final class TerminalSession {

    private static final int MAX_BYTES = 24 * 1024;
    private static final StreamCodec<NBTTagCompound> WIRE = StreamCodecs.of("faTerminalNBT", (buf, tag) -> {
        byte[] bytes = net.minecraft.nbt.CompressedStreamTools.compress(tag);
        if (bytes.length > MAX_BYTES) throw new java.io.IOException("Terminal payload too large");
        buf.writeShort(bytes.length);
        buf.writeBytes(bytes);
    }, buf -> {
        int length = buf.readUnsignedShort();
        if (length > MAX_BYTES || length > buf.readableBytes())
            throw new java.io.IOException("Invalid terminal payload");
        byte[] bytes = new byte[length];
        buf.readBytes(bytes);
        return net.minecraft.nbt.CompressedStreamTools
            .func_152457_a(bytes, new net.minecraft.nbt.NBTSizeTracker(2 * 1024 * 1024));
    });
    private final AEBaseContainer container;
    public final ActionHandler<NBTTagCompound> request;
    public final ObjectSyncHandler<NBTTagCompound> state;
    private NBTTagCompound reference;
    private IInterfaceViewable selected;
    private ItemStack expected;
    private int slot;
    private long interfaceId;
    private long interfaceMultiplier = 1;
    private String token = "";
    private long lastActionTick = Long.MIN_VALUE;
    private long reply;
    private ItemStack lastPattern;
    private long observedTick = Long.MIN_VALUE;
    private long reviewAfter = Long.MAX_VALUE;
    private boolean rememberedMode;
    private final IPatternTerminal.PatternEncodeListener encodeListener;

    public TerminalSession(AEBaseContainer container, SyncRegistrar registrar) {
        this.container = container;
        reference = readReference();
        ItemStack initial = currentPattern();
        lastPattern = initial == null ? null : initial.copy();
        var scope = registrar.child("factoryTerminal");
        state = scope.objectS2C(
            "state",
            SyncCodecs
                .of("faTerminalNBT", WIRE::write, WIRE::read, value -> (NBTTagCompound) value.copy(), Objects::equals),
            new NBTTagCompound());
        request = scope.actionC2S("request", WIRE)
            .onServerAction(this::handle);
        encodeListener = (terminal, pattern) -> {
            if (!terminal.isCraftingRecipe() && reference.hasKey("recipe") && pattern.hasTagCompound()) {
                pattern.getTagCompound()
                    .setTag("faRecipe", reference.copy());
                terminal.saveAEStackInv();
            }
        };
        if (container.getTarget() instanceof IPatternTerminal terminal)
            terminal.addPatternEncodeListeners(encodeListener);
        if (Platform.isServer()) publish("", false);
    }

    private ItemStack currentPattern() {
        if (!(container.getTarget() instanceof IPatternTerminal terminal)) return null;
        ItemStack stack = terminal.getInventoryByName(StorageName.CRAFTING_PATTERN.getName())
            .getStackInSlot(1);
        return stack;
    }

    /** Wait until the following game tick: native encoding notifies slots before its encode listeners run. */
    public void tick() {
        // Only a successfully opened main page changes the preference; settings/crafting dialogs do not.
        EntityPlayer player = container.getPlayerInv().player;
        if (!rememberedMode && player.openContainer == container) {
            for (TerminalMode mode : TerminalMode.values()) if (mode.gui.getContainerClass() == container.getClass()) {
                TerminalPreferences.remember(player, mode);
                rememberedMode = true;
                break;
            }
        }
        if (!(container.getTarget() instanceof IPatternTerminal)) return;
        long tick = container.getPlayerInv().player.worldObj.getTotalWorldTime();
        if (observedTick == tick) return;
        observedTick = tick;
        NBTTagCompound shared = readReference();
        if (!shared.equals(reference)) {
            reference = shared;
            publish("", false);
        }
        ItemStack current = currentPattern();
        if (!ItemStack.areItemStacksEqual(lastPattern, current)) {
            lastPattern = current == null ? null : current.copy();
            reviewAfter = tick + 1;
        } else if (tick >= reviewAfter) {
            reviewAfter = Long.MAX_VALUE;
            // Taking a pattern out leaves the editable ghost recipe in the native terminal.
            if (current != null) {
                NBTTagCompound restored = current.hasTagCompound() ? current.getTagCompound()
                    .getCompoundTag("faRecipe") : new NBTTagCompound();
                saveReference(restored);
                publish("", false);
            }
        }
    }

    public void clearReference() {
        saveReference(new NBTTagCompound());
        reviewAfter = Long.MAX_VALUE;
        ItemStack current = currentPattern();
        lastPattern = current == null ? null : current.copy();
        publish("", false);
    }

    public void send(String action) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("action", action);
        request.send(tag);
    }

    private NBTTagCompound readReference() {
        Object host = container.getTarget();
        int mode = container instanceof ContainerPatternTermEx ? 2 : 1;
        PartFactoryTerminal part = TerminalAccess.part(host);
        if (part != null) return part.recipe(mode);
        ItemStack wireless = TerminalAccess.wireless(host);
        return wireless != null && wireless.hasTagCompound() ? wireless.getTagCompound()
            .getCompoundTag("faRecipe" + mode) : new NBTTagCompound();
    }

    private void saveReference(NBTTagCompound value) {
        reference = (NBTTagCompound) value.copy();
        int mode = container instanceof ContainerPatternTermEx ? 2 : 1;
        PartFactoryTerminal part = TerminalAccess.part(container.getTarget());
        if (part != null) {
            part.recipe(mode, reference);
            return;
        }
        ItemStack wireless = TerminalAccess.wireless(container.getTarget());
        if (wireless != null) {
            wireless.getTagCompound()
                .setTag("faRecipe" + mode, reference.copy());
            container.getPlayerInv()
                .markDirty();
        }
    }

    private void handle(NBTTagCompound input) {
        try {
            IGrid grid = TerminalAccess.require(container, SecurityPermissions.CRAFT);
            // Bound expensive registry scans/transactions from a single open window.
            long tick = container.getPlayerInv().player.worldObj.getTotalWorldTime();
            if (lastActionTick == tick) throw new PatternRecipe.Failure("terminal_busy");
            lastActionTick = tick;
            switch (input.getString("action")) {
                case "mode":
                    switchMode(input.getInteger("mode"));
                    return;
                case "inventoryView":
                    inventoryView(input, grid);
                    return;
                case "import":
                    if (container instanceof ContainerCraftConfirm) {
                        // A plan is NEI's firstGui when the recipe was opened from its material list.
                        // Validate before closing it, then use the new native pattern window's action scope.
                        RecipeReference.resolve(input);
                        EntityPlayer player = container.getPlayerInv().player;
                        TerminalMode mode = TerminalPreferences.lastMode(player) == TerminalMode.EXPANDED
                            ? TerminalMode.EXPANDED
                            : TerminalMode.PATTERN;
                        switchMode(mode.ordinal());
                        if (!(player.openContainer instanceof TerminalContainer next)
                            || next.factoryautomation$terminal() == null
                            || next.factoryautomation$terminal() == this)
                            throw new PatternRecipe.Failure("terminal_unavailable");
                        next.factoryautomation$terminal()
                            .handle(input);
                        return;
                    }
                    importRecipe(input, grid);
                    break;
                case "clearReference":
                    clearReference();
                    return;
                case "importCrafting":
                    importCrafting(input);
                    return;
                case "send":
                    install(input, grid);
                    return;
                case "detail":
                    detail(input.getLong("interface"), input.getInteger("slot"), grid);
                    return;
                case "resize":
                    resize(input, grid);
                    return;
                default:
                    throw new PatternRecipe.Failure("invalid_request");
            }
            publish("", false);
        } catch (PatternRecipe.Failure failure) {
            publish(failure.code, true);
        } catch (Exception failure) {
            FactoryAutomation.LOG.error("Factory terminal action failed", failure);
            publish("terminal_action_failed", true);
        }
    }

    private void switchMode(int ordinal) {
        if (ordinal < 0 || ordinal >= TerminalMode.values().length) throw new PatternRecipe.Failure("invalid_request");
        TerminalMode mode = TerminalMode.values()[ordinal];
        EntityPlayer player = container.getPlayerInv().player;
        PartFactoryTerminal part = TerminalAccess.part(container.getTarget());
        if (part != null) {
            Platform.openGUI(player, part.getTile(), part.getSide(), mode.gui);
            return;
        }
        ItemStack stack = TerminalAccess.wireless(container.getTarget());
        if (mode == TerminalMode.INVENTORY) {
            stack.getTagCompound()
                .setBoolean(ItemFactoryWirelessTerminal.INVENTORY, true);
            container.setSwitchAbleGuiNext(5);
            Platform.openGUI(player, null, null, mode.gui, container.getTargetSlotIndex());
        } else {
            stack.getTagCompound()
                .removeTag(ItemFactoryWirelessTerminal.INVENTORY);
            container.setSwitchAbleGuiNext(mode.ordinal());
            ((ItemFactoryWirelessTerminal) stack.getItem()).switchTerminal(
                player,
                org.apache.commons.lang3.tuple.ImmutablePair.of(container.getTargetSlotIndex(), stack),
                com.glodblock.github.util.UltraTerminalModes.VALUES[mode.ordinal()]);
        }
    }

    private void inventoryView(NBTTagCompound input, IGrid root) {
        if (!(container instanceof ContainerMEMonitorable) || !TerminalSubnetView.isInventoryPage(container))
            throw new PatternRecipe.Failure("invalid_request");
        String selection = input.getString("subnet");
        EntityPlayer player = container.getPlayerInv().player;
        boolean valid = false;
        for (TerminalSubnetView.Option option : TerminalSubnetView.options(root, player))
            if (option.id.equals(selection)) {
                valid = true;
                break;
            }
        if (!valid) throw new PatternRecipe.Failure("invalid_request");
        TerminalPreferences.inventorySubnet(player, selection);
        switchMode(TerminalMode.INVENTORY.ordinal());
    }

    private void importCrafting(NBTTagCompound input) {
        if (!(container instanceof ContainerCraftConfirm)) throw new PatternRecipe.Failure("invalid_request");
        TerminalAccess.require(container, SecurityPermissions.BUILD, SecurityPermissions.EXTRACT);
        NBTTagList inputs = input.getTagList("inputs", 10);
        if (inputs.tagCount() != 9) throw new PatternRecipe.Failure("invalid_pattern");
        ItemStack[] grid = new ItemStack[9];
        for (int i = 0; i < grid.length; i++) {
            NBTTagCompound item = inputs.getCompoundTagAt(i);
            if (item.hasNoTags()) continue;
            grid[i] = ItemStack.loadItemStackFromNBT(item);
            if (grid[i] == null) throw new PatternRecipe.Failure("invalid_pattern");
            grid[i].stackSize = 1;
        }
        // Resolve before closing the plan or touching its saved draft. The client supplies no trusted output.
        PatternRecipe recipe = PatternRecipe.craftingGrid(grid, container.getPlayerInv().player.worldObj);
        recipe.prepare(java.util.Collections.emptyList());
        EntityPlayer player = container.getPlayerInv().player;
        // Expanded pattern terminals only support processing recipes, even if they were the last page used.
        switchMode(TerminalMode.PATTERN.ordinal());
        if (!(player.openContainer instanceof ContainerPatternTerm pattern) || pattern instanceof ContainerPatternTermEx
            || !(pattern instanceof TerminalContainer next)
            || next.factoryautomation$terminal() == null) throw new PatternRecipe.Failure("terminal_unavailable");
        TerminalAccess
            .require(pattern, SecurityPermissions.CRAFT, SecurityPermissions.BUILD, SecurityPermissions.EXTRACT);
        pattern.clear();
        put(
            pattern.getPatternTerminal()
                .getAEInventoryByName(StorageName.CRAFTING_INPUT),
            recipe.inputs);
        pattern.setCraftingMode(true);
        pattern.inputsSync.markDirty();
        pattern.outputsSync.markDirty();
        pattern.getPatternTerminal()
            .saveAEStackInv();
        next.factoryautomation$terminal()
            .publish("", false);
    }

    private void importRecipe(NBTTagCompound input, IGrid grid) throws Exception {
        if (!(container instanceof ContainerPatternTerm pattern)) throw new PatternRecipe.Failure("invalid_request");
        PatternRecipe recipe = RecipeReference.resolve(input);
        List<IAEItemStack> stock = new ArrayList<>();
        appeng.api.networking.storage.IStorageGrid storage = grid
            .getCache(appeng.api.networking.storage.IStorageGrid.class);
        for (IAEItemStack item : storage.getItemInventory()
            .getStorageList()) if (item.getStackSize() > 0) stock.add(item);
        recipe.prepare(stock);
        IPatternTerminal terminal = pattern.getPatternTerminal();
        boolean expanded = container instanceof ContainerPatternTermEx;
        int inLimit = expanded ? (recipe.outputs.length > 8 ? 8 : 32) : 9;
        int outLimit = expanded ? (recipe.outputs.length > 8 ? 32 : 8) : 3;
        if (recipe.inputs.length > inLimit || recipe.outputs.length > outLimit)
            throw new PatternRecipe.Failure("terminal_recipe_too_large");
        terminal.setCraftingRecipe(false);
        if (expanded) {
            ((IPatternTerminalEx) terminal).setInverted(recipe.outputs.length > 8);
            ((IPatternTerminalEx) terminal).setActivePage(0);
        }
        put(terminal.getAEInventoryByName(StorageName.CRAFTING_INPUT), recipe.inputs);
        put(terminal.getAEInventoryByName(StorageName.CRAFTING_OUTPUT), recipe.outputs);
        pattern.craftingModeSync.set(false);
        pattern.inputsSync.markDirty();
        pattern.outputsSync.markDirty();
        NBTTagCompound verified = RecipeReference.of(recipe.map, (gregtech.api.util.GTRecipe) recipe.nativeRecipe);
        verified.setInteger("eut", ((gregtech.api.util.GTRecipe) recipe.nativeRecipe).mEUt);
        verified.setInteger("duration", ((gregtech.api.util.GTRecipe) recipe.nativeRecipe).mDuration);
        NBTTagList catalysts = new NBTTagList();
        for (ItemStack item : recipe.catalysts) catalysts.appendTag(item.writeToNBT(new NBTTagCompound()));
        verified.setTag("catalysts", catalysts);
        saveReference(verified);
        reviewAfter = Long.MAX_VALUE;
        ItemStack current = currentPattern();
        lastPattern = current == null ? null : current.copy();
        terminal.saveAEStackInv();
    }

    private static void put(IAEStackInventory inventory, IAEStack<?>[] values) {
        for (int i = 0; i < inventory.getSizeInventory(); i++)
            inventory.putAEStackInSlot(i, i < values.length && values[i] != null ? values[i].copy() : null);
    }

    private void install(NBTTagCompound input, IGrid grid) throws Exception {
        if (!(container instanceof ContainerPatternTerm pattern)) throw new PatternRecipe.Failure("invalid_request");
        ItemStack current = currentPattern();
        if (current != null && (reviewAfter != Long.MAX_VALUE || !ItemStack.areItemStacksEqual(lastPattern, current))) {
            saveReference(
                current.hasTagCompound() ? current.getTagCompound()
                    .getCompoundTag("faRecipe") : new NBTTagCompound());
            lastPattern = current.copy();
            reviewAfter = Long.MAX_VALUE;
        } else reference = readReference();
        IPatternTerminal terminal = pattern.getPatternTerminal();
        PatternRecipe recipe;
        if (terminal.isCraftingRecipe()) {
            ItemStack[] crafting = new ItemStack[9];
            IAEStackInventory inventory = terminal.getAEInventoryByName(StorageName.CRAFTING_INPUT);
            for (int i = 0; i < 9; i++) {
                IAEStack<?> stack = inventory.getAEStackInSlot(i);
                if (stack != null && !(stack instanceof IAEItemStack))
                    throw new PatternRecipe.Failure("invalid_pattern");
                if (stack instanceof IAEItemStack item) crafting[i] = item.getItemStack();
            }
            recipe = PatternRecipe.craftingGrid(crafting, container.getPlayerInv().player.worldObj);
        } else {
            if (!reference.hasKey("recipe")) throw new PatternRecipe.Failure("terminal_machine_missing");
            recipe = RecipeReference.resolve(reference)
                .withDraft(stacks(terminal, StorageName.CRAFTING_INPUT), stacks(terminal, StorageName.CRAFTING_OUTPUT));
            recipe.terminalReference = (NBTTagCompound) reference.copy();
        }
        recipe.withMultiplier(positive(input.getString("multiplier")));
        recipe.substitute = terminal.isSubstitution();
        recipe.beSubstitute = terminal.canBeSubstitution();
        AutoPatternService.Result result = AutoPatternService
            .install(grid, container.getPlayerInv().player, container.getActionSource(), recipe);
        publish(result.existing ? "terminal_pattern_existing" : "terminal_pattern_sent", false);
    }

    private static IAEStack<?>[] stacks(IPatternTerminal terminal, StorageName name) {
        IAEStackInventory inventory = terminal.getAEInventoryByName(name);
        IAEStack<?>[] stacks = new IAEStack<?>[inventory.getSizeInventory()];
        for (int i = 0; i < stacks.length; i++) stacks[i] = inventory.getAEStackInSlot(i);
        return stacks;
    }

    private IInterfaceViewable provider(IGrid grid, IInventory inventory) {
        for (Class<? extends IInterfaceViewable> type : AEApi.instance()
            .registries()
            .interfaceTerminal()
            .getSupportedClasses())
            for (IGridNode node : grid.getMachines(type))
                if (node.isActive() && node.getMachine() instanceof IInterfaceViewable current
                    && current.getPatterns() == inventory
                    && current.getTileEntity() != null
                    && !current.getTileEntity()
                        .isInvalid())
                    return current;
        throw new PatternRecipe.Failure("interface_unavailable");
    }

    private void detail(long id, int index, IGrid grid) {
        if (!(container instanceof ContainerInterfaceTerminal)) throw new PatternRecipe.Failure("invalid_request");
        Object entry = ((TerminalInterfaceTracking) container).factoryautomation$tracked()
            .get(id);
        if (!(entry instanceof TerminalTrackedInventory tracker))
            throw new PatternRecipe.Failure("interface_unavailable");
        IInterfaceViewable current = provider(grid, tracker.factoryautomation$patterns());
        IInventory inventory = current.getPatterns();
        if (index < 0 || index >= Math.min(current.numSlots(), inventory.getSizeInventory()))
            throw new PatternRecipe.Failure("invalid_request");
        ItemStack stack = inventory.getStackInSlot(index);
        if (stack == null || stack.stackSize != 1 || !(stack.getItem() instanceof ICraftingPatternItem))
            throw new PatternRecipe.Failure("invalid_pattern");
        selected = current;
        slot = index;
        interfaceId = id;
        expected = stack.copy();
        interfaceMultiplier = 1;
        token = UUID.randomUUID()
            .toString();
        publish("", false);
    }

    private void resize(NBTTagCompound input, IGrid grid) {
        TerminalAccess
            .require(container, SecurityPermissions.BUILD, SecurityPermissions.INJECT, SecurityPermissions.EXTRACT);
        if (selected == null || !token.equals(input.getString("token")))
            throw new PatternRecipe.Failure("slot_changed");
        provider(grid, selected.getPatterns());
        ICraftingPatternDetails details = ((ICraftingPatternItem) expected.getItem())
            .getPatternForItem(expected.copy(), container.getPlayerInv().player.worldObj);
        if (details == null || details.isCraftable()) throw new PatternRecipe.Failure("pattern_amount_processing_only");
        long multiplier = positive(input.getString("count"));
        ItemStack resized = PatternEditing.scale(expected, details, multiplier, interfaceMultiplier);
        PatternEditing.replace(selected, slot, expected, resized, container.getPlayerInv().player.worldObj);
        expected = resized.copy();
        interfaceMultiplier = multiplier;
        token = UUID.randomUUID()
            .toString();
        // scheduleUpdate refreshes providers and metadata, but does not send changes to an existing pattern slot.
        NBTTagList changed = new NBTTagList();
        changed.appendTag(resized.writeToNBT(new NBTTagCompound()));
        PacketInterfaceTerminalUpdate update = new PacketInterfaceTerminalUpdate();
        update.addOverwriteEntry(interfaceId)
            .setItems(new int[] { slot }, changed);
        update.encode();
        NetworkHandler.instance
            .sendTo(update, (net.minecraft.entity.player.EntityPlayerMP) container.getPlayerInv().player);
        publish("terminal_pattern_saved", false);
    }

    public static long positive(String value) {
        if (!value.matches("[1-9][0-9]{0,18}")) throw new PatternRecipe.Failure("invalid_pattern_amount");
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException overflow) {
            throw new PatternRecipe.Failure("pattern_amount_overflow");
        }
    }

    private void publish(String message, boolean error) {
        NBTTagCompound value = new NBTTagCompound();
        value.setLong("reply", ++reply);
        value.setTag("reference", reference.copy());
        value.setString("message", message);
        value.setBoolean("error", error);
        if (Platform.isServer() && TerminalSubnetView.isInventoryPage(container)) {
            EntityPlayer player = container.getPlayerInv().player;
            List<TerminalSubnetView.Option> options = TerminalSubnetView.options(
                TerminalSubnetView.root(container.getTarget()),
                player);
            String selectedSubnet = TerminalPreferences.inventorySubnet(player);
            boolean validSelection = false;
            NBTTagList available = new NBTTagList();
            for (TerminalSubnetView.Option option : options) {
                NBTTagCompound entry = new NBTTagCompound();
                entry.setString("id", option.id);
                entry.setString("kind", option.kind);
                entry.setInteger("index", option.index);
                entry.setInteger("dimension", option.dimension);
                entry.setInteger("x", option.x);
                entry.setInteger("y", option.y);
                entry.setInteger("z", option.z);
                available.appendTag(entry);
                if (option.id.equals(selectedSubnet)) validSelection = true;
            }
            if (!validSelection) {
                selectedSubnet = TerminalSubnetView.ALL;
                TerminalPreferences.inventorySubnet(player, selectedSubnet);
            }
            value.setTag("subnets", available);
            value.setString("subnet", selectedSubnet);
        }
        if (selected != null) {
            value.setString("token", token);
            value.setLong("interface", interfaceId);
            value.setInteger("slot", slot);
            value.setLong("multiplier", interfaceMultiplier);
            value.setTag("pattern", expected.writeToNBT(new NBTTagCompound()));
        }
        try {
            if (net.minecraft.nbt.CompressedStreamTools.compress(value).length > MAX_BYTES) {
                value.removeTag("pattern");
                value.setString("message", "terminal_recipe_too_large");
                value.setBoolean("error", true);
            }
        } catch (java.io.IOException failure) {
            throw new IllegalStateException(failure);
        }
        state.set(value);
    }
}
