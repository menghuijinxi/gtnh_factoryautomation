package dev.gtnh.factoryautomation.assembly;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.util.GTUtility;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;

/** Read-only material summaries, separate from the inventory interfaces used to extract real materials. */
public final class AssemblyWaila {

    public static final String TAG = "factoryAssemblyInfo";
    private static final String[] SECTIONS = { "cached", "reserved", "processing", "refund" };
    private static final int COLLAPSED_ROWS = 6;

    private AssemblyWaila() {}

    public static NBTTagCompound controller(AssemblyDispatchController controller) {
        List<AssemblyPatternInput> sources = controller.sources();
        AssemblyStacks cached = new AssemblyStacks();
        Set<UUID> networks = new LinkedHashSet<>();
        for (AssemblyPatternInput source : sources) collect(source, cached, networks);
        return describe(
            AssemblyDispatchData.get().ledger,
            controller.identity(),
            null,
            cached,
            networks,
            controller.operational(),
            sources.size());
    }

    public static NBTTagCompound source(AssemblyPatternInput source) {
        AssemblyStacks cached = new AssemblyStacks();
        Set<UUID> networks = new LinkedHashSet<>();
        collect(source, cached, networks);
        return describe(
            AssemblyDispatchData.get().ledger,
            null,
            source.identity(),
            cached,
            networks,
            source.controller() != null && source.controller()
                .operational() && AssemblyRuntime.online(source),
            1);
    }

    private static void collect(AssemblyPatternInput source, AssemblyStacks cached, Set<UUID> networks) {
        if (source.wirelessBinding()
            .network() != null)
            networks.add(
                source.wirelessBinding()
                    .network());
        MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME>[] slots = source.dispatchSlots();
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == null) continue;
            if (source.origin(i) != null) networks.add(source.origin(i));
            for (ItemStack item : slots[i].getItemInputs()) cached.add(item);
            for (FluidStack fluid : slots[i].getFluidInputs()) cached.add(fluid);
        }
    }

    public static NBTTagCompound describe(AssemblyLedger ledger, UUID master, UUID source, AssemblyStacks cached,
        Set<UUID> networks, boolean ready, int sourceCount) {
        AssemblyStacks reserved = new AssemblyStacks(), processing = new AssemblyStacks(),
            refund = new AssemblyStacks();
        int waiting = 0, started = 0;
        Set<UUID> origins = new LinkedHashSet<>(networks);
        for (AssemblyLedger.Ticket ticket : ledger.tickets()) {
            if (master != null && !master.equals(ticket.master) || source != null && !source.equals(ticket.source))
                continue;
            origins.add(ticket.network);
            AssemblyStacks remainder = ticket.remainder();
            AssemblyStacks target = ticket.started() ? processing : reserved;
            for (ItemStack item : remainder.items) target.add(item);
            for (FluidStack fluid : remainder.fluids) target.add(fluid);
            if (ticket.started()) started++;
            else waiting++;
        }
        // Returns belong to the original supply network, and may include another controller on that network.
        for (UUID origin : origins) {
            AssemblyStacks pending = ledger.refunds()
                .get(origin);
            if (pending == null) continue;
            for (ItemStack item : pending.items) refund.add(item);
            for (FluidStack fluid : pending.fluids) refund.add(fluid);
        }
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("ready", ready);
        tag.setBoolean("controller", master != null);
        tag.setInteger("sources", sourceCount);
        tag.setInteger("waiting", waiting);
        tag.setInteger("started", started);
        tag.setTag("cached", rows(cached));
        tag.setTag("reserved", rows(reserved));
        tag.setTag("processing", rows(processing));
        tag.setTag("refund", rows(refund));
        return tag;
    }

    /** Keep exact item/fluid identity and NBT, and sum counts beyond one GT stack's int limit. */
    public static NBTTagList rows(AssemblyStacks stacks) {
        Map<NBTTagCompound, Long> amounts = new LinkedHashMap<>();
        for (ItemStack item : stacks.items) {
            if (item == null || item.stackSize <= 0) continue;
            ItemStack unit = item.copy();
            unit.stackSize = 1;
            NBTTagCompound key = new NBTTagCompound();
            key.setTag("item", GTUtility.saveItem(unit));
            amounts.merge(key, (long) item.stackSize, Long::sum);
        }
        for (FluidStack fluid : stacks.fluids) {
            if (fluid == null || fluid.amount <= 0) continue;
            FluidStack unit = fluid.copy();
            unit.amount = 1;
            NBTTagCompound key = new NBTTagCompound();
            key.setTag("fluid", unit.writeToNBT(new NBTTagCompound()));
            amounts.merge(key, (long) fluid.amount, Long::sum);
        }
        NBTTagList rows = new NBTTagList();
        for (Map.Entry<NBTTagCompound, Long> amount : amounts.entrySet()) {
            NBTTagCompound row = (NBTTagCompound) amount.getKey()
                .copy();
            row.setLong("amount", amount.getValue());
            rows.appendTag(row);
        }
        return rows;
    }

    public static void append(List<String> lines, NBTTagCompound packet, boolean expanded) {
        if (!packet.hasKey(TAG, 10)) return;
        NBTTagCompound tag = packet.getCompoundTag(TAG);
        lines.add(
            (tag.getBoolean("ready") ? EnumChatFormatting.GREEN : EnumChatFormatting.YELLOW) + StatCollector
                .translateToLocal("factoryautomation.assembly." + (tag.getBoolean("ready") ? "ready" : "waiting")));
        lines.add(
            EnumChatFormatting.GRAY + (tag.getBoolean("controller")
                ? StatCollector.translateToLocalFormatted(
                    "factoryautomation.assembly.counts",
                    tag.getInteger("sources"),
                    tag.getInteger("waiting"),
                    tag.getInteger("started"))
                : StatCollector.translateToLocalFormatted(
                    "factoryautomation.assembly.waila.batches",
                    tag.getInteger("waiting"),
                    tag.getInteger("started"))));
        boolean empty = true;
        for (String section : SECTIONS) {
            NBTTagList rows = tag.getTagList(section, 10);
            if (rows.tagCount() == 0) continue;
            empty = false;
            lines.add(
                EnumChatFormatting.AQUA
                    + StatCollector.translateToLocal("factoryautomation.assembly.waila." + section));
            int count = expanded ? rows.tagCount() : Math.min(COLLAPSED_ROWS, rows.tagCount());
            for (int i = 0; i < count; i++) {
                NBTTagCompound row = rows.getCompoundTagAt(i);
                String name;
                boolean fluid = row.hasKey("fluid", 10);
                if (fluid) {
                    FluidStack stack = FluidStack.loadFluidStackFromNBT(row.getCompoundTag("fluid"));
                    if (stack == null) continue;
                    name = stack.getLocalizedName();
                } else {
                    ItemStack stack = GTUtility.loadItem(row.getCompoundTag("item"));
                    if (stack == null) continue;
                    name = stack.getDisplayName();
                }
                lines.add(
                    "  " + name
                        + ": "
                        + EnumChatFormatting.GOLD
                        + java.text.NumberFormat.getIntegerInstance(java.util.Locale.ROOT)
                            .format(row.getLong("amount"))
                        + (fluid ? " mB" : "")
                        + EnumChatFormatting.RESET);
            }
            if (rows.tagCount() > count) lines.add(
                EnumChatFormatting.GRAY + StatCollector
                    .translateToLocalFormatted("factoryautomation.assembly.waila.more", rows.tagCount() - count));
        }
        if (empty) lines
            .add(EnumChatFormatting.GRAY + StatCollector.translateToLocal("factoryautomation.assembly.waila.empty"));
    }
}
