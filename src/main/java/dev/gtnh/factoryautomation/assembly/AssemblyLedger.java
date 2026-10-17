package dev.gtnh.factoryautomation.assembly;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.util.GTUtility;

/** Server-thread ledger. Only this object owns material once it leaves a pattern cache. */
public final class AssemblyLedger {

    public static final class Ticket {

        public final UUID id, master, line, source, pattern, network;
        public final int recipeHash;
        public int parallel;
        private final ItemStack[] stages;
        private final FluidStack[] fluids;
        private int nextStage;

        public Ticket(UUID master, UUID line, UUID source, UUID pattern, UUID network, int recipeHash, int parallel,
            ItemStack[] stages, FluidStack[] fluids) {
            this(UUID.randomUUID(), master, line, source, pattern, network, recipeHash, parallel, stages, fluids, 0);
        }

        private Ticket(UUID id, UUID master, UUID line, UUID source, UUID pattern, UUID network, int recipeHash,
            int parallel, ItemStack[] stages, FluidStack[] fluids, int nextStage) {
            this.id = id;
            this.master = master;
            this.line = line;
            this.source = source;
            this.pattern = pattern;
            this.network = network;
            this.recipeHash = recipeHash;
            this.parallel = parallel;
            this.stages = stages;
            this.fluids = fluids;
            this.nextStage = nextStage;
        }

        public boolean started() {
            return nextStage > 0;
        }

        public int nextStage() {
            return nextStage;
        }

        public int length() {
            return stages.length;
        }

        public ItemStack item(int stage) {
            return stages[stage] == null ? null : stages[stage].copy();
        }

        public FluidStack fluid(int index) {
            return index < fluids.length && fluids[index] != null ? fluids[index].copy() : null;
        }

        public Ticket split(int count) {
            if (started() || count <= 0 || count >= parallel)
                throw new IllegalArgumentException("Invalid reservation split");
            ItemStack[] restItems = new ItemStack[stages.length];
            FluidStack[] restFluids = new FluidStack[fluids.length];
            for (int i = 0; i < stages.length; i++) {
                restItems[i] = stages[i].copy();
                stages[i].stackSize = (int) ((long) stages[i].stackSize * count / parallel);
                restItems[i].stackSize -= stages[i].stackSize;
            }
            for (int i = 0; i < fluids.length; i++) {
                restFluids[i] = fluids[i].copy();
                fluids[i].amount = (int) ((long) fluids[i].amount * count / parallel);
                restFluids[i].amount -= fluids[i].amount;
            }
            Ticket rest = new Ticket(
                master,
                line,
                source,
                pattern,
                network,
                recipeHash,
                parallel - count,
                restItems,
                restFluids);
            parallel = count;
            return rest;
        }

        /** Stage 0 consumes all launch fluids atomically with its item. Duplicate/out-of-order calls fail. */
        public boolean consume(int stage) {
            if (stage != nextStage || stage >= stages.length) return false;
            stages[stage] = null;
            if (stage == 0) java.util.Arrays.fill(fluids, null);
            nextStage++;
            return true;
        }

        /** A detached view of real, unconsumed material; safe for display and refund planning. */
        public AssemblyStacks remainder() {
            AssemblyStacks stacks = new AssemblyStacks();
            for (ItemStack stack : stages) stacks.add(stack);
            for (FluidStack stack : fluids) stacks.add(stack);
            return stacks;
        }

        private NBTTagCompound save() {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("id", id.toString());
            tag.setString("master", master.toString());
            tag.setString("line", line.toString());
            tag.setString("source", source.toString());
            tag.setString("pattern", pattern.toString());
            tag.setString("network", network.toString());
            tag.setInteger("recipe", recipeHash);
            tag.setInteger("parallel", parallel);
            tag.setInteger("next", nextStage);
            tag.setInteger("length", stages.length);
            NBTTagList items = new NBTTagList();
            for (int i = 0; i < stages.length; i++) {
                if (stages[i] == null) continue;
                NBTTagCompound item = GTUtility.saveItem(stages[i]);
                item.setInteger("stage", i);
                items.appendTag(item);
            }
            tag.setTag("stages", items);
            AssemblyStacks liquid = new AssemblyStacks();
            for (FluidStack fluid : fluids) liquid.add(fluid);
            tag.setTag("fluids", liquid.save());
            return tag;
        }

        private static Ticket load(NBTTagCompound tag) {
            int length = tag.getInteger("length"), next = tag.getInteger("next"), parallel = tag.getInteger("parallel");
            if (length < 1 || length > 16 || next < 0 || next > length || parallel < 1)
                throw new IllegalArgumentException("Invalid assembly reservation state");
            ItemStack[] items = new ItemStack[length];
            NBTTagList list = tag.getTagList("stages", 10);
            for (int i = 0; i < list.tagCount(); i++) {
                NBTTagCompound entry = list.getCompoundTagAt(i);
                int stage = entry.getInteger("stage");
                if (stage < next || stage >= length || items[stage] != null)
                    throw new IllegalArgumentException("Invalid assembly stage");
                items[stage] = GTUtility.loadItem(entry);
                if (items[stage] == null || items[stage].stackSize <= 0)
                    throw new IllegalArgumentException("Missing reserved assembly item");
            }
            for (int i = next; i < length; i++)
                if (items[i] == null) throw new IllegalArgumentException("Incomplete assembly reservation");
            return new Ticket(
                UUID.fromString(tag.getString("id")),
                UUID.fromString(tag.getString("master")),
                UUID.fromString(tag.getString("line")),
                UUID.fromString(tag.getString("source")),
                UUID.fromString(tag.getString("pattern")),
                UUID.fromString(tag.getString("network")),
                tag.getInteger("recipe"),
                parallel,
                items,
                AssemblyStacks.load(tag.getCompoundTag("fluids")).fluids.toArray(new FluidStack[0]),
                next);
        }
    }

    private final Map<UUID, Ticket> tickets = new LinkedHashMap<>();
    private final Map<UUID, AssemblyStacks> refunds = new LinkedHashMap<>();

    public void add(Ticket ticket) {
        if (tickets.putIfAbsent(ticket.id, ticket) != null) throw new IllegalStateException("Duplicate reservation");
    }

    public Ticket get(UUID id) {
        return tickets.get(id);
    }

    public List<Ticket> tickets() {
        return new ArrayList<>(tickets.values());
    }

    public Map<UUID, AssemblyStacks> refunds() {
        return refunds;
    }

    public void refund(UUID network, AssemblyStacks stacks) {
        AssemblyStacks pending = refunds.computeIfAbsent(network, ignored -> new AssemblyStacks());
        for (ItemStack item : stacks.items) pending.add(item);
        for (FluidStack fluid : stacks.fluids) pending.add(fluid);
    }

    public void cancelPattern(UUID source, UUID pattern) {
        for (Ticket ticket : tickets())
            if (ticket.source.equals(source) && ticket.pattern.equals(pattern) && !ticket.started()) release(ticket.id);
    }

    public void release(UUID id) {
        Ticket ticket = tickets.remove(id);
        if (ticket != null) refund(ticket.network, ticket.remainder());
    }

    public AssemblyStacks takeUnstarted(UUID id) {
        Ticket ticket = tickets.get(id);
        if (ticket == null || ticket.started()) return null;
        tickets.remove(id);
        return ticket.remainder();
    }

    public void abortLine(UUID line) {
        for (Ticket ticket : tickets()) if (ticket.line.equals(line)) release(ticket.id);
    }

    public void interruptLine(UUID line) {
        for (Ticket ticket : tickets()) if (ticket.line.equals(line) && ticket.started()) release(ticket.id);
    }

    public void abortMaster(UUID master) {
        for (Ticket ticket : tickets()) if (ticket.master.equals(master)) release(ticket.id);
    }

    public void abortSource(UUID source) {
        for (Ticket ticket : tickets()) if (ticket.source.equals(source)) release(ticket.id);
    }

    public void complete(UUID id) {
        Ticket ticket = tickets.get(id);
        if (ticket == null || ticket.nextStage != ticket.length())
            throw new IllegalStateException("Incomplete assembly");
        tickets.remove(id);
    }

    /** Ordinary assembly lines debit every item and fluid together, after all native launch checks. */
    public boolean consumeBatch(UUID id, int parallel) {
        Ticket ticket = tickets.get(id);
        if (ticket == null || ticket.started() || parallel <= 0 || parallel > ticket.parallel) return false;
        if (parallel < ticket.parallel) add(ticket.split(parallel));
        for (int stage = 0; stage < ticket.length(); stage++) ticket.consume(stage);
        complete(id);
        return true;
    }

    public NBTTagCompound save() {
        NBTTagCompound tag = new NBTTagCompound();
        NBTTagList list = new NBTTagList();
        for (Ticket ticket : tickets.values()) list.appendTag(ticket.save());
        tag.setTag("tickets", list);
        NBTTagList returns = new NBTTagList();
        for (Map.Entry<UUID, AssemblyStacks> entry : refunds.entrySet()) {
            NBTTagCompound pending = entry.getValue()
                .save();
            pending.setString(
                "network",
                entry.getKey()
                    .toString());
            returns.appendTag(pending);
        }
        tag.setTag("refunds", returns);
        return tag;
    }

    public static AssemblyLedger load(NBTTagCompound tag) {
        AssemblyLedger ledger = new AssemblyLedger();
        NBTTagList list = tag.getTagList("tickets", 10);
        for (int i = 0; i < list.tagCount(); i++) ledger.add(Ticket.load(list.getCompoundTagAt(i)));
        NBTTagList returns = tag.getTagList("refunds", 10);
        for (int i = 0; i < returns.tagCount(); i++) {
            NBTTagCompound pending = returns.getCompoundTagAt(i);
            ledger.refund(UUID.fromString(pending.getString("network")), AssemblyStacks.load(pending));
        }
        return ledger;
    }
}
