package dev.gtnh.factoryautomation.assembly;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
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
import dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime;
import dev.gtnh.factoryautomation.mixin.AccessorAssemblyLine;
import ggfab.mte.MTEAdvAssLine;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;

/** Server-thread service discovery. Material ownership lives in WorldSavedData, never in this registry. */
public final class AssemblyRuntime {

    private static final Set<AssemblyDispatchController> masters = new LinkedHashSet<>();
    private static final Map<UUID, WeakReference<MTEAdvAssLine>> lines = new HashMap<>();

    private AssemblyRuntime() {}

    public static void register(AssemblyDispatchController controller) {
        masters.add(controller);
    }

    public static void clear() {
        masters.clear();
        lines.clear();
    }

    public static void track(UUID identity, MTEAdvAssLine line) {
        WeakReference<MTEAdvAssLine> previous = lines.get(identity);
        if (previous == null || previous.get() != line) lines.put(identity, new WeakReference<>(line));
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
                    // Keep enough shared material to fill existing live pipelines before admitting another line.
                    // This is a scheduling budget only: material remains in the original pattern cache.
                    int spare = spareCapacity(bus, line, source, i, recipe, data.ledger);
                    int available = AssemblyPlan
                        .maximum(recipe, items, fluids, (int) Math.min(Integer.MAX_VALUE, (long) maximum + spare));
                    int parallel = Math.min(maximum, Math.max(0, available - spare));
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

    private static int spareCapacity(AssemblyInputBus bus, UUID requester, AssemblyPatternInput source, int slot,
        RecipeAssemblyLine recipe, AssemblyLedger ledger) {
        Map<UUID, Long> owned = new HashMap<>();
        Map<UUID, Integer> running = new HashMap<>();
        for (AssemblyLedger.Ticket ticket : ledger.tickets()) {
            if (!ticket.source.equals(source.identity()) || !ticket.pattern.equals(source.revision(slot))
                || ticket.recipeHash != recipe.getPersistentHash()) continue;
            owned.merge(ticket.line, (long) ticket.parallel, Long::sum);
            if (ticket.started()) running.put(ticket.line, ticket.parallel);
        }
        // A running line may replenish its own pipeline immediately.
        if (running.containsKey(requester)) return 0;
        long spare = 0;
        for (UUID identity : running.keySet()) {
            WeakReference<MTEAdvAssLine> reference = lines.get(identity);
            MTEAdvAssLine line = reference == null ? null : reference.get();
            if (line == null) {
                lines.remove(identity);
                continue;
            }
            if (!(line.getBaseMetaTileEntity() instanceof net.minecraft.tileentity.TileEntity tile)
                || !WirelessRuntime.loaded(tile)
                || line.getBaseMetaTileEntity()
                    .getMetaTileEntity() != line
                || !line.getBaseMetaTileEntity()
                    .isAllowedToWork())
                continue;
            AccessorAssemblyLine nativeLine = (AccessorAssemblyLine) line;
            if (nativeLine.factoryautomation$currentRecipe() == null || nativeLine.factoryautomation$currentRecipe()
                .getPersistentHash() != recipe.getPersistentHash()
                || nativeLine.factoryautomation$stuck()
                || !((AssemblyLineAccess) line).factoryautomation$assemblyState()
                    .connected(line)
                || line.mInputBusses.isEmpty()
                || !sameNetwork(bus, line.mInputBusses.get(0))) continue;
            long capacity = (long) nativeLine.factoryautomation$currentParallel() * recipe.mInputs.length;
            spare += Math.max(0, capacity - owned.get(identity));
        }
        return (int) Math.min(Integer.MAX_VALUE, spare);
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
