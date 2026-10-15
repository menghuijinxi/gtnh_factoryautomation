package dev.gtnh.factoryautomation.assembly;

import java.util.Arrays;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

import ggfab.mte.MTEAdvAssLine;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;
import gregtech.api.util.GTUtility;
import gregtech.api.util.OverclockCalculator;

/** Per-line ownership links, saved alongside the native slice progress array. */
public final class AssemblyLineState {

    private UUID identity = UUID.randomUUID();
    private final UUID[] stages = new UUID[16];
    private UUID pending;

    public boolean managed(MTEAdvAssLine line) {
        return pending != null || Arrays.stream(stages)
            .anyMatch(id -> id != null)
            || line.mInputBusses.stream()
                .anyMatch(bus -> bus instanceof AssemblyInputBus)
            || line.mInputHatches.stream()
                .anyMatch(hatch -> hatch instanceof AssemblyInputHatch);
    }

    public boolean connected(MTEAdvAssLine line) {
        if (line.mInputBusses.isEmpty() || !(line.mInputBusses.get(0) instanceof AssemblyInputBus first)) return false;
        for (Object bus : line.mInputBusses)
            if (!(bus instanceof AssemblyInputBus) || !AssemblyRuntime.sameNetwork(first, bus)) return false;
        for (Object hatch : line.mInputHatches)
            if (!(hatch instanceof AssemblyInputHatch) || !AssemblyRuntime.sameNetwork(first, hatch)) return false;
        AssemblyLedger ledger = AssemblyDispatchData.get().ledger;
        for (UUID id : stages) if (id != null) {
            AssemblyLedger.Ticket ticket = ledger.get(id);
            if (ticket == null || !ticket.line.equals(identity) || !AssemblyRuntime.available(ticket.master, first))
                return false;
        }
        return AssemblyRuntime.online(first);
    }

    public int ensure(MTEAdvAssLine line, RecipeAssemblyLine recipe, int requested, long voltage, long eut,
        int maxBatch) {
        if (!connected(line) || line.mInputBusses.size() < recipe.mInputs.length
            || line.mInputHatches.size() < recipe.mFluidInputs.length) return 0;
        AssemblyDispatchData data = AssemblyDispatchData.get();
        AssemblyLedger.Ticket existing = pending == null ? null : data.ledger.get(pending);
        if (existing != null && existing.recipeHash != recipe.getPersistentHash()) {
            if (!AssemblyRuntime.restoreCache(existing)) return 0;
            existing = null;
            pending = null;
        }
        AssemblyInputBus first = (AssemblyInputBus) line.mInputBusses.get(0);
        if (existing == null) {
            // Reattach an unstarted split reservation after cancellation/reload, without allocating again.
            for (AssemblyLedger.Ticket ticket : data.ledger.tickets())
                if (ticket.line.equals(identity) && !ticket.started()
                    && ticket.recipeHash == recipe.getPersistentHash()
                    && AssemblyRuntime.available(ticket.master, first)) {
                        existing = ticket;
                        break;
                    }
        }
        if (existing == null) {
            if (voltage < recipe.mEUt || eut < (long) recipe.mEUt * recipe.mInputs.length) return 0;
            OverclockCalculator calculator = new OverclockCalculator().setRecipeEUt(recipe.mEUt)
                .setDurationUnderOneTickSupplier(() -> (double) recipe.mDuration / recipe.mInputs.length)
                .setParallel(1)
                .setEUt(eut / recipe.mInputs.length)
                .setLaserOC(true)
                .setMaxRegularOverclocks(GTUtility.getTier(voltage) - GTUtility.getTier(recipe.mEUt));
            int maximum = Math.max(1, GTUtility.safeInt((long) calculator.calculateMultiplierUnderOneTick(), 0));
            if (line.isBatchModeEnabled()) maximum = GTUtility.safeInt((long) maximum * maxBatch, 0);
            existing = AssemblyRuntime.reserve(first, identity, recipe, maximum);
        }
        if (existing == null || !AssemblyRuntime.available(existing.master, first)) return 0;
        pending = existing.id;
        dirty(line);
        return Math.min(requested, existing.parallel);
    }

    public FluidStack firstFluid(MTEAdvAssLine line, int index) {
        AssemblyLedger.Ticket ticket = pending == null ? null : AssemblyDispatchData.get().ledger.get(pending);
        FluidStack fluid = ticket == null ? null : ticket.fluid(index);
        if (fluid != null && line.isBatchModeEnabled())
            fluid.amount = GTUtility.safeInt((long) fluid.amount * ticket.length(), 0);
        return fluid;
    }

    public boolean consume(MTEAdvAssLine line, RecipeAssemblyLine recipe, int parallel, int stage) {
        if (recipe == null || stage >= recipe.mInputs.length || !connected(line) || stages[stage] != null) return false;
        AssemblyDispatchData data = AssemblyDispatchData.get();
        AssemblyLedger.Ticket ticket;
        if (stage == 0) {
            ticket = pending == null ? null : data.ledger.get(pending);
            if (ticket == null || ticket.started()
                || ticket.parallel < parallel
                || ticket.recipeHash != recipe.getPersistentHash()) return false;
            if (ticket.parallel > parallel) data.ledger.add(ticket.split(parallel));
        } else ticket = stages[stage - 1] == null ? null : data.ledger.get(stages[stage - 1]);
        if (ticket == null || ticket.parallel != parallel || !ticket.consume(stage)) return false;
        stages[stage] = ticket.id;
        if (stage == 0) pending = null;
        else stages[stage - 1] = null;
        data.markDirty();
        dirty(line);
        return true;
    }

    public void complete(MTEAdvAssLine line, int stage) {
        if (stages[stage] == null) return;
        AssemblyDispatchData data = AssemblyDispatchData.get();
        data.ledger.complete(stages[stage]);
        stages[stage] = null;
        data.markDirty();
        dirty(line);
    }

    public void releasePending(MTEAdvAssLine line) {
        if (line.getBaseMetaTileEntity() == null) return;
        AssemblyDispatchData data = AssemblyDispatchData.get();
        for (AssemblyLedger.Ticket ticket : data.ledger.tickets())
            if (ticket.line.equals(identity) && !ticket.started()) AssemblyRuntime.restoreCache(ticket);
        pending = null;
        data.markDirty();
        dirty(line);
    }

    public void abort(MTEAdvAssLine line) {
        AssemblyDispatchData data = AssemblyDispatchData.get();
        data.ledger.abortLine(identity);
        data.markDirty();
        pending = null;
        Arrays.fill(stages, null);
        dirty(line);
    }

    public void interrupt(MTEAdvAssLine line) {
        AssemblyDispatchData data = AssemblyDispatchData.get();
        data.ledger.interruptLine(identity);
        data.markDirty();
        Arrays.fill(stages, null);
        // Pending and split reservations have not started and remain available after reconnection.
        dirty(line);
    }

    private void dirty(MTEAdvAssLine line) {
        if (line.getBaseMetaTileEntity() != null) line.getBaseMetaTileEntity()
            .markDirty();
    }

    public void save(NBTTagCompound tag) {
        NBTTagCompound state = new NBTTagCompound();
        state.setString("line", identity.toString());
        if (pending != null) state.setString("pending", pending.toString());
        for (int i = 0; i < stages.length; i++)
            if (stages[i] != null) state.setString("stage" + i, stages[i].toString());
        tag.setTag("factoryAssembly", state);
    }

    public void load(NBTTagCompound tag) {
        NBTTagCompound state = tag.getCompoundTag("factoryAssembly");
        if (state.hasKey("line")) identity = UUID.fromString(state.getString("line"));
        pending = state.hasKey("pending") ? UUID.fromString(state.getString("pending")) : null;
        Arrays.fill(stages, null);
        for (int i = 0; i < stages.length; i++)
            if (state.hasKey("stage" + i)) stages[i] = UUID.fromString(state.getString("stage" + i));
    }
}
