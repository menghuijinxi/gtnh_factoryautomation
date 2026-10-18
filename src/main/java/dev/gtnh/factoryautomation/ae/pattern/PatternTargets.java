package dev.gtnh.factoryautomation.ae.pattern;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.AEApi;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.storage.data.IAEStack;
import appeng.api.util.IInterfaceViewable;
import appeng.helpers.IInterfaceHost;
import appeng.tile.crafting.TileMolecularAssembler;
import appeng.util.InventoryAdaptor;
import gregtech.api.interfaces.IConfigurationCircuitSupport;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSolidifier;

/** Finds loaded, active native pattern providers and their actual output faces; never searches unloaded chunks. */
public final class PatternTargets {

    private PatternTargets() {}

    public static final class Target {

        public final IInterfaceViewable provider;
        public final IInventory inventory;
        public final TileEntity machine;
        public final long voltage;
        public final int slot, occupied;
        private final PatternRecipe recipe;
        private final List<TileEntity> receivers;

        Target(IInterfaceViewable provider, TileEntity machine, long voltage) {
            this(provider, machine, voltage, null);
        }

        Target(IInterfaceViewable provider, TileEntity machine, long voltage, PatternRecipe recipe) {
            this(provider, machine, voltage, recipe, Collections.singletonList(machine));
        }

        Target(IInterfaceViewable provider, TileEntity machine, long voltage, PatternRecipe recipe,
            List<TileEntity> receivers) {
            this.provider = provider;
            this.inventory = provider.getPatterns();
            this.machine = machine;
            this.voltage = voltage;
            this.recipe = recipe;
            this.receivers = new ArrayList<>(receivers);
            int first = -1, used = 0;
            int size = Math.min(provider.numSlots(), inventory.getSizeInventory());
            for (int i = 0; i < size; i++) {
                if (inventory.getStackInSlot(i) == null) {
                    if (first < 0) first = i;
                } else used++;
            }
            this.slot = first;
            this.occupied = used;
        }

        void validate() {
            if (recipe == null) return;
            Search current = search(recipe, Collections.singletonList(provider));
            if (current.targets.stream()
                .noneMatch(
                    t -> t.receivers.size() == receivers.size() && receivers.stream()
                        .allMatch(
                            receiver -> t.receivers.stream()
                                .anyMatch(currentReceiver -> currentReceiver == receiver))))
                throw new PatternRecipe.Failure(
                    current.targets.isEmpty() ? current.failureCode() : "pattern_target_changed");
        }
    }

    /** Shared diagnostics for web and game callers. No machine inventory is changed by a search. */
    public static final class Search {

        public final List<Target> targets = new ArrayList<>();
        private PatternTargetFailure failure;

        private void reject(PatternTargetFailure reason) {
            if (reason != null && (failure == null || reason.priority > failure.priority)) failure = reason;
        }

        public String failureCode() {
            return failure == null ? "no_matching_pattern_target" : failure.code;
        }
    }

    private static final class Machine {

        final TileEntity controller;
        final IMetaTileEntity meta;
        final List<IMetaTileEntity> owners;

        Machine(IMetaTileEntity meta, TileEntity controller) {
            this(meta, controller, Collections.singletonList(meta));
        }

        Machine(IMetaTileEntity meta, TileEntity controller, List<IMetaTileEntity> owners) {
            this.meta = meta;
            this.controller = controller;
            this.owners = owners;
        }

        Machine sharingWith(Machine other) {
            List<IMetaTileEntity> combined = new ArrayList<>(owners);
            for (IMetaTileEntity owner : other.owners) if (combined.stream()
                .noneMatch(existing -> existing == owner)) combined.add(owner);
            return new Machine(meta, controller, combined);
        }

        Machine retainingOwnersOf(Machine other) {
            List<IMetaTileEntity> common = new ArrayList<>();
            for (IMetaTileEntity owner : owners) if (other.owners.stream()
                .anyMatch(candidate -> candidate == owner)) common.add(owner);
            return selecting(common);
        }

        Machine selecting(List<IMetaTileEntity> candidates) {
            IMetaTileEntity selected = candidates.stream()
                .min(Comparator.comparingLong(MachineRecipeChecks::voltage))
                .orElse(null);
            return selected == null ? null
                : new Machine(
                    selected,
                    selected == meta ? controller : (TileEntity) selected.getBaseMetaTileEntity(),
                    candidates);
        }

        long voltage() {
            return owners.stream()
                .mapToLong(MachineRecipeChecks::voltage)
                .min()
                .orElse(0);
        }
    }

    public static List<Target> find(IGrid grid, PatternRecipe recipe) {
        return search(grid, recipe).targets;
    }

    public static Search search(IGrid grid, PatternRecipe recipe) {
        return search(recipe, providers(grid));
    }

    static List<Target> find(PatternRecipe recipe, List<IInterfaceViewable> providers) {
        return search(recipe, providers).targets;
    }

    static Search search(PatternRecipe recipe, List<IInterfaceViewable> providers) {
        Search search = new Search();
        boolean requiresItems = java.util.Arrays.stream(recipe.inputs)
            .anyMatch(stack -> stack instanceof appeng.api.storage.data.IAEItemStack);
        boolean requiresFluids = java.util.Arrays.stream(recipe.inputs)
            .anyMatch(stack -> stack instanceof appeng.api.storage.data.IAEFluidStack);
        boolean requiresConfiguration = recipe.kind == PatternRecipe.Kind.MACHINE
            && (!recipe.catalysts.isEmpty() || ((GTRecipe) recipe.nativeRecipe).mSpecialItems != null);
        Map<TileEntity, Machine> inputs = new IdentityHashMap<>();
        if (recipe.kind == PatternRecipe.Kind.MACHINE) {
            Set<World> worlds = Collections.newSetFromMap(new IdentityHashMap<>());
            for (IInterfaceViewable provider : providers) worlds.add(
                provider.getTileEntity()
                    .getWorldObj());
            for (World world : worlds) {
                if (world.loadedTileEntityList.size() > 32768) throw new PatternRecipe.Failure("machine_scan_limit");
                for (Object raw : world.loadedTileEntityList) if (raw instanceof TileEntity tile && !tile.isInvalid()
                    && tile instanceof IGregTechTileEntity base
                    && base.getMetaTileEntity() instanceof MTEMultiBlockBase multi) {
                        // Keep every owner so any capable controller may accept a shared hatch's recipe.
                        Machine machine = new Machine(multi, tile);
                        for (MTEHatchInputBus bus : multi.mInputBusses) addHatch(inputs, bus, machine);
                        for (MTEHatch hatch : multi.mInputHatches) addHatch(inputs, hatch, machine);
                        for (IDualInputHatch hatch : multi.mDualInputHatches) {
                            IGregTechTileEntity baseHatch = hatch.getBaseMetaTileEntity();
                            if (baseHatch instanceof TileEntity tileHatch && !tileHatch.isInvalid())
                                addInput(inputs, tileHatch, machine);
                        }
                    }
            }
        }
        List<Target> found = search.targets;
        for (IInterfaceViewable provider : providers) {
            TileEntity own = provider.getTileEntity();
            if (recipe.kind == PatternRecipe.Kind.CRAFTING && provider.isCraftingPatternProvider()) {
                if (provider instanceof MTEMultiBlockBase multi && !multi.mMachine) continue;
                found.add(new Target(provider, own, 0, recipe));
                continue;
            }
            if (recipe.kind == PatternRecipe.Kind.MACHINE && !(provider instanceof IInterfaceHost)) {
                Machine machine = matching(own, inputs.get(own), recipe, search);
                if (machine != null) {
                    IMetaTileEntity receiver = own instanceof IGregTechTileEntity base ? base.getMetaTileEntity()
                        : null;
                    // Native pattern providers feed their own hatch; supported AE stack types alone do not prove
                    // that this hatch accepts those ingredients (or supplies the required ghost configuration).
                    if (supports(provider, recipe) && (!requiresItems || acceptsItems(receiver))
                        && (!requiresFluids || acceptsFluids(receiver, ForgeDirection.UNKNOWN))
                        && (!requiresConfiguration || hasItemConfiguration(receiver)))
                        found.add(
                            new Target(
                                provider,
                                machine.controller,
                                machine.voltage(),
                                recipe,
                                Collections.singletonList(own)));
                    else search.reject(PatternTargetFailure.PATH);
                }
                continue;
            }
            if (!(provider instanceof IInterfaceHost host)) continue;
            boolean supported = supports(provider, recipe);
            TileEntity matched = null;
            Machine matchedMachine = null;
            List<TileEntity> receivers = new ArrayList<>();
            long voltage = 0;
            boolean ambiguous = false, itemInput = false, fluidInput = false, configuredInput = false;
            for (ForgeDirection direction : host.getTargets()) {
                if (direction == ForgeDirection.UNKNOWN) continue;
                int x = own.xCoord + direction.offsetX, y = own.yCoord + direction.offsetY,
                    z = own.zCoord + direction.offsetZ;
                World world = own.getWorldObj();
                if (!world.blockExists(x, y, z)) continue;
                TileEntity adjacent = world.getTileEntity(x, y, z);
                if (adjacent == null || adjacent.isInvalid()) continue;
                if (recipe.kind == PatternRecipe.Kind.CRAFTING && adjacent instanceof TileMolecularAssembler) {
                    if (matched == null) matched = adjacent;
                    receivers.add(adjacent);
                    continue;
                }
                Machine machine = recipe.kind == PatternRecipe.Kind.MACHINE
                    ? matching(adjacent, machine(adjacent, inputs), recipe, search)
                    : null;
                if (machine != null) {
                    if (!supported) {
                        search.reject(PatternTargetFailure.PATH);
                        continue;
                    }
                    if (adjacent instanceof IGregTechTileEntity base
                        && base.getMetaTileEntity() instanceof MTEBasicMachine basic
                        && !basic.isInputFacing(direction.getOpposite())) {
                        ambiguous = true;
                        search.reject(PatternTargetFailure.PATH);
                        continue;
                    }
                    if (adjacent instanceof IGregTechTileEntity base
                        && base.getMetaTileEntity() instanceof MTEHatchInputBus
                        && base.getFrontFacing() != direction.getOpposite()) {
                        ambiguous = true;
                        search.reject(PatternTargetFailure.PATH);
                        continue;
                    }
                    if (matchedMachine != null) {
                        machine = machine.retainingOwnersOf(matchedMachine);
                        if (machine == null) {
                            ambiguous = true;
                            search.reject(PatternTargetFailure.AMBIGUOUS);
                            continue;
                        }
                    }
                    matchedMachine = machine;
                    matched = machine.controller;
                    receivers.add(adjacent);
                    voltage = machine.voltage();
                    if (adjacent instanceof IGregTechTileEntity base && acceptsItems(base.getMetaTileEntity()))
                        itemInput = true;
                    if (adjacent instanceof IGregTechTileEntity base && hasItemConfiguration(base.getMetaTileEntity()))
                        configuredInput = true;
                    if (adjacent instanceof IGregTechTileEntity base
                        && acceptsFluids(base.getMetaTileEntity(), direction.getOpposite())) fluidInput = true;
                    continue;
                }
                // Native interfaces may send to ANY accepting output face. Reject a second, incompatible receiver.
                if (InventoryAdaptor.getAdaptor(adjacent, direction.getOpposite()) != null) ambiguous = true;
                if (adjacent instanceof net.minecraftforge.fluids.IFluidHandler fluidHandler)
                    for (IAEStack<?> input : recipe.inputs)
                        if (input instanceof appeng.api.storage.data.IAEFluidStack fluid
                            && fluidHandler.canFill(direction.getOpposite(), fluid.getFluid())) ambiguous = true;
            }
            if (matched != null && !ambiguous
                && (recipe.kind != PatternRecipe.Kind.MACHINE || !requiresItems || itemInput)
                && (!requiresConfiguration || configuredInput)
                && (recipe.kind != PatternRecipe.Kind.MACHINE || !requiresFluids || fluidInput))
                found.add(new Target(provider, matched, voltage, recipe, receivers));
            else if (matched != null)
                search.reject(ambiguous ? PatternTargetFailure.AMBIGUOUS : PatternTargetFailure.PATH);
        }
        found.sort(
            Comparator.comparingLong((Target t) -> t.voltage)
                .thenComparingInt(t -> t.occupied)
                .thenComparingInt(
                    t -> t.provider.getLocation()
                        .getDimension())
                .thenComparingInt(t -> t.provider.getLocation().x)
                .thenComparingInt(t -> t.provider.getLocation().y)
                .thenComparingInt(t -> t.provider.getLocation().z));
        return search;
    }

    public static List<IInterfaceViewable> providers(IGrid grid) {
        List<IInterfaceViewable> providers = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Class<? extends IInterfaceViewable> type : AEApi.instance()
            .registries()
            .interfaceTerminal()
            .getSupportedClasses()) for (IGridNode node : grid.getMachines(type)) {
                if (!node.isActive() || !(node.getMachine() instanceof IInterfaceViewable provider)
                    || !seen.add(provider)
                    || provider.getPatterns() == null
                    || provider.getTileEntity() == null
                    || provider.getTileEntity()
                        .isInvalid())
                    continue;
                // Hidden interfaces still accept patterns in game; terminal visibility is not a permission setting.
                providers.add(provider);
                if (providers.size() > 4096) throw new PatternRecipe.Failure("machine_scan_limit");
            }
        return providers;
    }

    private static void addHatch(Map<TileEntity, Machine> inputs, MTEHatch hatch, Machine machine) {
        IGregTechTileEntity base = hatch.getBaseMetaTileEntity();
        if (base instanceof TileEntity tile && !tile.isInvalid()) {
            addInput(inputs, tile, machine);
        }
    }

    private static void addInput(Map<TileEntity, Machine> inputs, TileEntity tile, Machine machine) {
        Machine old = inputs.get(tile);
        inputs.put(tile, old == null ? machine : old.sharingWith(machine));
    }

    private static Machine machine(TileEntity tile, Map<TileEntity, Machine> inputs) {
        if (tile instanceof IGregTechTileEntity base && base.getMetaTileEntity() instanceof MTEBasicMachine basic)
            return new Machine(basic, tile);
        return inputs.get(tile);
    }

    private static boolean supports(IInterfaceViewable provider, PatternRecipe recipe) {
        for (IAEStack<?> stack : recipe.inputs)
            if (stack != null && java.util.Arrays.stream(provider.getSupportedStackTypes())
                .noneMatch(type -> type == stack.getStackType())) return false;
        return true;
    }

    private static boolean hasItemConfiguration(IMetaTileEntity meta) {
        return meta instanceof MTEBasicMachine || meta instanceof MTEHatchInputBus
            || meta instanceof IDualInputHatch
            || meta instanceof MTEHatchSolidifier;
    }

    private static boolean acceptsItems(IMetaTileEntity meta) {
        // TST's solidifier inherits the item bus and dual-input contracts, but its item slots are molds/circuits.
        return meta instanceof MTEBasicMachine
            || (meta instanceof MTEHatchInputBus || meta instanceof IDualInputHatch) && !isTstSolidifier(meta);
    }

    private static boolean acceptsFluids(IMetaTileEntity meta, ForgeDirection side) {
        if (meta instanceof IDualInputHatch dual) return dual.supportsFluids();
        return (meta instanceof MTEBasicMachine || meta instanceof MTEHatchInput)
            && (side == ForgeDirection.UNKNOWN || meta.isLiquidInput(side));
    }

    private static Machine matching(TileEntity target, Machine machine, PatternRecipe recipe, Search search) {
        if (machine == null) return null;
        List<IMetaTileEntity> capable = new ArrayList<>();
        for (IMetaTileEntity owner : machine.owners) {
            if (!MachineRecipeChecks.supports(owner, recipe.map)) continue;
            PatternTargetFailure reason = MachineRecipeChecks.check(owner, recipe);
            if (reason != null) {
                search.reject(reason);
                continue;
            }
            capable.add(owner);
        }
        Machine selected = machine.selecting(capable);
        return selected != null && matchesConfiguration(target, recipe, search) ? selected : null;
    }

    private static boolean matchesConfiguration(TileEntity target, PatternRecipe recipe, Search search) {
        if (!(target instanceof IGregTechTileEntity base)) return recipe.catalysts.isEmpty();
        IMetaTileEntity meta = base.getMetaTileEntity();
        if (!hasItemConfiguration(meta)) return true; // ordinary fluid hatch; cannot provide catalysts
        List<ItemStack> configured = new ArrayList<>();
        if (meta instanceof MTEBasicMachine basic) {
            if (!basicCanRun(basic, (GTRecipe) recipe.nativeRecipe)) {
                search.reject(PatternTargetFailure.CAPACITY);
                return false;
            }
            for (int i = basic.getInputSlot(); i < basic.getInputSlot() + basic.mInputSlotCount; i++) {
                ItemStack item = basic.getStackInSlot(i);
                if (item != null) configured.add(item);
            }
        } else if (meta instanceof IDualInputHatch dual) {
            for (ItemStack item : dual.getSharedItems()) if (item != null) configured.add(item);
            if (!recipe.catalysts.isEmpty() && !ProgrammingHatchConfiguration.append(meta, configured)) {
                search.reject(PatternTargetFailure.UNSUPPORTED);
                return false;
            }
            if (isTstSolidifier(meta)) {
                // TST's mold/circuit slots remain available when empty of fluid; inventories() hides them then.
                // Match the optional type by name so TST is not required to load this service.
                for (int i = 0; i < meta.getSizeInventory(); i++) {
                    ItemStack item = meta.getStackInSlot(i);
                    if (item != null) configured.add(item);
                }
            }
        } else if (meta instanceof MTEHatchInputBus bus) {
            for (int i = 0; i < bus.getSizeInventory(); i++) {
                ItemStack item = bus.getStackInSlot(i);
                if (item != null) configured.add(item);
            }
        } else if (meta instanceof MTEHatchSolidifier solidifier) {
            configured.addAll(solidifier.getNonConsumableItems());
        }
        if (!(meta instanceof IDualInputHatch) && meta instanceof IConfigurationCircuitSupport circuit
            && circuit.allowSelectCircuit()) {
            ItemStack item = meta.getStackInSlot(circuit.getCircuitSlot());
            if (item != null) configured.add(item);
        }
        GTRecipe nativeRecipe = (GTRecipe) recipe.nativeRecipe;
        if (!catalystsMatch(nativeRecipe, configured)) {
            search.reject(PatternTargetFailure.CATALYST);
            return false;
        }
        if (nativeRecipe.mSpecialItems != null) {
            boolean valid = false;
            if (meta instanceof MTEBasicMachine basic) {
                ItemStack special = basic.getStackInSlot(basic.getSpecialSlotIndex());
                Object required = nativeRecipe.mSpecialItems;
                if (required instanceof ItemStack item) valid = GTUtility.areUnificationsEqual(special, item, false);
                else if (required instanceof List<?>choices) valid = choices.stream()
                    .anyMatch(
                        item -> item instanceof ItemStack
                            && GTUtility.areUnificationsEqual(special, (ItemStack) item, false));
            }
            if (!valid) search.reject(PatternTargetFailure.SPECIAL_SLOT);
            return valid;
        }
        return true;
    }

    private static boolean isTstSolidifier(IMetaTileEntity meta) {
        for (Class<?> type = meta.getClass(); type != null; type = type.getSuperclass())
            if ("com.Nxer.TwistSpaceTechnology.common.machine.singleBlock.hatch.GT_MetaTileEntity_Hatch_Solidify"
                .equals(type.getName())) return true;
        return false;
    }

    static boolean catalystsMatch(GTRecipe recipe, List<ItemStack> configured) {
        for (GTRecipe.RecipeItemInput catalyst : recipe.getCachedCombinedItemInputs())
            if (catalyst.inputAmount == 0 && configured.stream()
                .noneMatch(catalyst::matchesType)) return false;
        return true;
    }

    private static boolean basicCanRun(MTEBasicMachine machine, GTRecipe recipe) {
        int inputs = 0, outputs = 0;
        for (ItemStack item : recipe.mInputs) if (item != null) {
            if (item.stackSize == 0 && machine.allowSelectCircuit()
                && PatternRecipe.same(item, machine.getStackInSlot(machine.getCircuitSlot()))) continue;
            inputs++;
            if (item.stackSize > Math.min(64, item.getMaxStackSize())) return false;
        }
        for (ItemStack item : recipe.mOutputs) if (item != null && item.stackSize > 0) {
            outputs++;
            if (item.stackSize > Math.min(64, item.getMaxStackSize())) return false;
        }
        if (inputs > machine.mInputSlotCount || outputs > machine.mOutputItems.length) return false;
        int fluidInputs = 0, fluidOutputs = 0;
        for (net.minecraftforge.fluids.FluidStack fluid : recipe.mFluidInputs) if (fluid != null && fluid.amount > 0) {
            if (++fluidInputs > 1 || fluid.amount > machine.getCapacity()) return false;
        }
        for (net.minecraftforge.fluids.FluidStack fluid : recipe.mFluidOutputs) if (fluid != null && fluid.amount > 0) {
            if (++fluidOutputs > 1 || fluid.amount > machine.getCapacity()) return false;
        }
        return true;
    }
}
