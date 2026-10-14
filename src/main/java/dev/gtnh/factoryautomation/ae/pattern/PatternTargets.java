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
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.common.tileentities.machines.IDualInputHatch;

/** Finds loaded, active native pattern providers and their actual output faces; never searches unloaded chunks. */
public final class PatternTargets {

    private PatternTargets() {}

    public static final class Target {

        public final IInterfaceViewable provider;
        public final IInventory inventory;
        public final TileEntity machine;
        public final long voltage;
        public final int slot, occupied;

        Target(IInterfaceViewable provider, TileEntity machine, long voltage) {
            this.provider = provider;
            this.inventory = provider.getPatterns();
            this.machine = machine;
            this.voltage = voltage;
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
    }

    private static final class Machine {

        final RecipeMap<?> map;
        final long voltage;
        final TileEntity controller;

        Machine(RecipeMap<?> map, long voltage, TileEntity controller) {
            this.map = map;
            this.voltage = voltage;
            this.controller = controller;
        }
    }

    public static List<Target> find(IGrid grid, PatternRecipe recipe) {
        return find(recipe, providers(grid));
    }

    static List<Target> find(PatternRecipe recipe, List<IInterfaceViewable> providers) {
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
                    && base.getMetaTileEntity() instanceof MTEMultiBlockBase multi
                    && multi.mMachine
                    && multi.getRecipeMap() == recipe.map) {
                        Machine machine = new Machine(recipe.map, multi.getMaxInputVoltage(), tile);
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
        List<Target> found = new ArrayList<>();
        for (IInterfaceViewable provider : providers) {
            TileEntity own = provider.getTileEntity();
            if (recipe.kind == PatternRecipe.Kind.CRAFTING && provider.isCraftingPatternProvider()) {
                if (provider instanceof MTEMultiBlockBase multi && !multi.mMachine) continue;
                found.add(new Target(provider, own, 0));
                continue;
            }
            if (recipe.kind == PatternRecipe.Kind.MACHINE && !(provider instanceof IInterfaceHost)) {
                Machine machine = inputs.get(own);
                if (machine != null && supports(provider, recipe) && matches(own, machine, recipe))
                    found.add(new Target(provider, machine.controller, machine.voltage));
                continue;
            }
            if (!(provider instanceof IInterfaceHost host) || !supports(provider, recipe)) continue;
            TileEntity matched = null;
            long voltage = 0;
            boolean ambiguous = false, itemInput = false, fluidInput = false;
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
                    continue;
                }
                Machine machine = machine(adjacent, inputs);
                if (recipe.kind == PatternRecipe.Kind.MACHINE && machine != null
                    && matches(adjacent, machine, recipe)) {
                    if (adjacent instanceof IGregTechTileEntity base
                        && base.getMetaTileEntity() instanceof MTEBasicMachine basic
                        && !basic.isInputFacing(direction.getOpposite())) {
                        ambiguous = true;
                        continue;
                    }
                    if (adjacent instanceof IGregTechTileEntity base
                        && base.getMetaTileEntity() instanceof MTEHatchInputBus
                        && base.getFrontFacing() != direction.getOpposite()) {
                        ambiguous = true;
                        continue;
                    }
                    if (matched != null && matched != machine.controller) ambiguous = true;
                    matched = machine.controller;
                    voltage = machine.voltage;
                    if (adjacent instanceof IGregTechTileEntity base
                        && (base.getMetaTileEntity() instanceof MTEBasicMachine
                            || base.getMetaTileEntity() instanceof MTEHatchInputBus
                            || base.getMetaTileEntity() instanceof IDualInputHatch))
                        itemInput = true;
                    if (adjacent instanceof IGregTechTileEntity base
                        && ((base.getMetaTileEntity() instanceof MTEBasicMachine
                            || base.getMetaTileEntity() instanceof MTEHatchInput) && base.getMetaTileEntity()
                                .isLiquidInput(direction.getOpposite())
                            || base.getMetaTileEntity() instanceof IDualInputHatch dual && dual.supportsFluids()))
                        fluidInput = true;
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
                && (recipe.kind != PatternRecipe.Kind.MACHINE || itemInput
                    || recipe.catalysts.isEmpty() && ((GTRecipe) recipe.nativeRecipe).mSpecialItems == null
                        && java.util.Arrays.stream(recipe.inputs)
                            .noneMatch(s -> s instanceof appeng.api.storage.data.IAEItemStack))
                && (recipe.kind != PatternRecipe.Kind.MACHINE || fluidInput
                    || java.util.Arrays.stream(recipe.inputs)
                        .noneMatch(s -> s instanceof appeng.api.storage.data.IAEFluidStack)))
                found.add(new Target(provider, matched, voltage));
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
        return found;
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
        Machine old = inputs.put(tile, machine);
        if (old != null && old.controller != machine.controller) inputs.put(tile, new Machine(null, 0, tile));
    }

    private static Machine machine(TileEntity tile, Map<TileEntity, Machine> inputs) {
        if (tile instanceof IGregTechTileEntity base && base.getMetaTileEntity() instanceof MTEBasicMachine basic)
            return new Machine(basic.getRecipeMap(), basic.maxEUInput(), tile);
        return inputs.get(tile);
    }

    private static boolean supports(IInterfaceViewable provider, PatternRecipe recipe) {
        for (IAEStack<?> stack : recipe.inputs)
            if (stack != null && java.util.Arrays.stream(provider.getSupportedStackTypes())
                .noneMatch(type -> type == stack.getStackType())) return false;
        return true;
    }

    private static boolean matches(TileEntity target, Machine machine, PatternRecipe recipe) {
        if (machine.map != recipe.map || machine.voltage < Math.max(0, ((GTRecipe) recipe.nativeRecipe).mEUt))
            return false;
        if (!(target instanceof IGregTechTileEntity base)) return recipe.catalysts.isEmpty();
        IMetaTileEntity meta = base.getMetaTileEntity();
        if (!(meta instanceof MTEBasicMachine) && !(meta instanceof MTEHatchInputBus)
            && !(meta instanceof IDualInputHatch)) return true; // fluid hatch
        List<ItemStack> configured = new ArrayList<>();
        if (meta instanceof MTEBasicMachine basic) {
            if (!basicCanRun(basic, (GTRecipe) recipe.nativeRecipe)) return false;
            for (int i = basic.getInputSlot(); i < basic.getInputSlot() + basic.mInputSlotCount; i++) {
                ItemStack item = basic.getStackInSlot(i);
                if (item != null) configured.add(item);
            }
            if (basic.allowSelectCircuit() && basic.getStackInSlot(basic.getCircuitSlot()) != null)
                configured.add(basic.getStackInSlot(basic.getCircuitSlot()));
        } else if (meta instanceof IDualInputHatch dual) {
            for (ItemStack item : dual.getSharedItems()) if (item != null) configured.add(item);
        } else if (meta instanceof MTEHatchInputBus bus) {
            for (int i = 0; i < bus.getSizeInventory(); i++) {
                ItemStack item = bus.getStackInSlot(i);
                if (item != null) configured.add(item);
            }
        }
        GTRecipe nativeRecipe = (GTRecipe) recipe.nativeRecipe;
        if (!catalystsMatch(nativeRecipe, configured)) return false;
        if (nativeRecipe.mSpecialItems != null) {
            if (!(meta instanceof MTEBasicMachine basic)) return false;
            ItemStack special = basic.getStackInSlot(basic.getSpecialSlotIndex());
            Object required = nativeRecipe.mSpecialItems;
            if (required instanceof ItemStack item) return GTUtility.areUnificationsEqual(special, item, false);
            if (required instanceof List<?>choices) return choices.stream()
                .anyMatch(
                    item -> item instanceof ItemStack
                        && GTUtility.areUnificationsEqual(special, (ItemStack) item, false));
            return false;
        }
        return true;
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
