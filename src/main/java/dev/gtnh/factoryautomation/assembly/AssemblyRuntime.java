package dev.gtnh.factoryautomation.assembly;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.networking.IGridNode;
import appeng.api.networking.security.MachineSource;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import appeng.me.helpers.IGridProxyable;
import appeng.util.Platform;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import dev.gtnh.factoryautomation.ae.wireless.WirelessBinding;
import dev.gtnh.factoryautomation.ae.wireless.WirelessHatch;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;

/** Server-thread service discovery. Material ownership lives in WorldSavedData, never in this registry. */
public final class AssemblyRuntime {

    private static final Set<AssemblyDispatchController> masters = new LinkedHashSet<>();

    private AssemblyRuntime() {}

    public static void register(AssemblyDispatchController controller) {
        masters.add(controller);
    }

    public static void clear() {
        masters.clear();
    }

    public static boolean online(Object endpoint) {
        return endpoint instanceof WirelessHatch hatch && endpoint instanceof IGridProxyable ae
            && hatch.wirelessBinding()
                .endpoint()
                .loaded()
            && hatch.wirelessBinding()
                .network() != null
            && "online".equals(
                hatch.wirelessBinding()
                    .status())
            && ae.getProxy()
                .isActive();
    }

    public static boolean sameNetwork(Object first, Object second) {
        if (!online(first) || !online(second)) return false;
        WirelessBinding a = ((WirelessHatch) first).wirelessBinding(), b = ((WirelessHatch) second).wirelessBinding();
        IGridNode an = ((IGridProxyable) first).getProxy()
            .getNode(),
            bn = ((IGridProxyable) second).getProxy()
                .getNode();
        return a.network()
            .equals(b.network())
            && a.world()
                .equals(b.world())
            && an != null
            && bn != null
            && an.getGrid() == bn.getGrid();
    }

    public static boolean available(UUID id, AssemblyInputBus bus) {
        for (AssemblyDispatchController master : loadedMasters()) if (master.identity()
            .equals(id) && master.operational()
            && sameNetwork(master.port(), bus)) return true;
        return false;
    }

    private static ArrayList<AssemblyDispatchController> loadedMasters() {
        masters.removeIf(master -> !master.loaded());
        return new ArrayList<>(masters);
    }

    public static AssemblyLedger.Ticket reserve(AssemblyInputBus bus, UUID line, RecipeAssemblyLine recipe,
        int maximum) {
        AssemblyDispatchData data = AssemblyDispatchData.get();
        for (AssemblyDispatchController master : loadedMasters()) {
            if (!master.operational() || !sameNetwork(bus, master.port())) continue;
            for (AssemblyPatternInput source : master.sources()) {
                if (!online(source) || source.controller() != master
                    || source.wirelessBinding()
                        .network() == null)
                    continue;
                MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME>[] slots = source.dispatchSlots();
                for (int i = 0; i < slots.length; i++) {
                    MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot = slots[i];
                    if (slot == null || !AssemblyPlan.matches(recipe, slot.getPatternDetails())) continue;
                    ItemStack[] items = slot.getItemInputs();
                    FluidStack[] fluids = slot.getFluidInputs();
                    int parallel = AssemblyPlan.maximum(recipe, items, fluids, maximum);
                    if (parallel <= 0) continue;
                    AssemblyPlan plan = AssemblyPlan.create(recipe, items, fluids, parallel);
                    AssemblyLedger.Ticket ticket = new AssemblyLedger.Ticket(
                        master.identity(),
                        line,
                        source.identity(),
                        source.revision(i),
                        source.origin(i),
                        recipe.getPersistentHash(),
                        parallel,
                        plan.stages,
                        plan.fluids);
                    plan.withdraw(items, fluids);
                    data.ledger.add(ticket);
                    data.markDirty();
                    source.getBaseMetaTileEntity()
                        .markDirty();
                    return ticket;
                }
            }
        }
        return null;
    }

    /** A failed recipe probe returns custody to the still-installed pattern, keeping its AE job supplied. */
    public static boolean restoreCache(AssemblyLedger.Ticket ticket) {
        for (AssemblyDispatchController master : loadedMasters()) {
            if (!master.identity()
                .equals(ticket.master)) continue;
            for (AssemblyPatternInput source : master.sources()) {
                if (!source.identity()
                    .equals(ticket.source) || source.getBaseMetaTileEntity() == null) continue;
                MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME>[] slots = source.dispatchSlots();
                for (int i = 0; i < slots.length; i++) {
                    if (slots[i] == null || !source.revision(i)
                        .equals(ticket.pattern) || !ticket.network.equals(source.origin(i))) continue;
                    AssemblyDispatchData data = AssemblyDispatchData.get();
                    AssemblyStacks rest = data.ledger.takeUnstarted(ticket.id);
                    if (rest == null) return false;
                    dev.gtnh.factoryautomation.mixin.AccessorAssemblyPatternSlot access = (dev.gtnh.factoryautomation.mixin.AccessorAssemblyPatternSlot) (Object) slots[i];
                    access.factoryautomation$items()
                        .addAll(rest.items);
                    access.factoryautomation$fluids()
                        .addAll(rest.fluids);
                    source.getBaseMetaTileEntity()
                        .markDirty();
                    data.markDirty();
                    return true;
                }
            }
        }
        return false;
    }

    public static void refund(WirelessHatch endpoint) {
        if (!online(endpoint)) return;
        AssemblyDispatchData data = AssemblyDispatchData.get();
        UUID network = endpoint.wirelessBinding()
            .network();
        for (UUID previous : new ArrayList<>(
            data.ledger.refunds()
                .keySet())) {
            UUID resolved = dev.gtnh.factoryautomation.ae.wireless.WirelessNetworkData.get()
                .directory()
                .resolve(previous);
            if (!previous.equals(network) && network.equals(resolved)) {
                AssemblyStacks moved = data.ledger.refunds()
                    .remove(previous);
                data.ledger.refund(network, moved);
            }
        }
        AssemblyStacks pending = data.ledger.refunds()
            .get(network);
        if (pending == null) return;
        AENetworkProxy proxy = ((IGridProxyable) endpoint).getProxy();
        MachineSource action = new MachineSource(
            (appeng.api.networking.security.IActionHost) endpoint.wirelessBinding()
                .endpoint()
                .tile());
        try {
            for (ItemStack item : pending.items) {
                if (item.stackSize <= 0) continue;
                IAEItemStack rest = Platform.poweredInsert(
                    proxy.getEnergy(),
                    proxy.getStorage()
                        .getItemInventory(),
                    AEItemStack.create(item),
                    action);
                item.stackSize = rest == null ? 0 : (int) rest.getStackSize();
            }
            for (FluidStack fluid : pending.fluids) {
                if (fluid.amount <= 0) continue;
                IAEFluidStack rest = Platform.poweredInsert(
                    proxy.getEnergy(),
                    proxy.getStorage()
                        .getFluidInventory(),
                    AEFluidStack.create(fluid),
                    action);
                fluid.amount = rest == null ? 0 : (int) rest.getStackSize();
            }
        } catch (GridAccessException ignored) {
            // The remaining real stacks stay in the saved return queue.
        }
        if (pending.empty()) data.ledger.refunds()
            .remove(network);
        data.markDirty();
    }
}
