package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** Allocate the currently available materials once, preserving destinations that cannot yet be replaced. */
final class BlueprintBuild {

    final List<BlueprintPlan.Change> changes = new ArrayList<>();
    final BlueprintBill bill = new BlueprintBill();
    final BlueprintBill returns = new BlueprintBill();
    boolean complete;
    private final BlueprintBill budget = new BlueprintBill();
    private final int rotation;

    BlueprintBuild(BlueprintPlan plan) {
        complete = plan.bill.sufficient();
        rotation = plan.rotation;
        for (BlueprintBill.Entry entry : plan.bill.entries)
            budget.add(entry.item, Math.min(entry.required, entry.available));
        Map<BlockPos, BlueprintData.Cell> destinations = new LinkedHashMap<>();
        for (BlueprintPlan.Change change : plan.changes) destinations.put(change.position, change.old);
        List<BlueprintPlan.Change> ordered = new ArrayList<>(plan.changes);
        // Allocate masters first, then defer mirrors whose referenced master cannot yet be installed.
        ordered.sort(
            java.util.Comparator.comparingInt(change -> change.target.settings.hasKey("inputMirrorMaster") ? 1 : 0));
        for (BlueprintPlan.Change change : ordered) {
            int[] master = change.target.settings.getIntArray("inputMirrorMaster");
            if (master.length == 3) {
                BlockPos relative = new BlockPos(master[0], master[1], master[2]);
                BlueprintData.Cell expected = plan.data.cellAt(relative);
                BlueprintData.Cell actual = destinations.get(plan.data.place(relative, plan.origin, rotation));
                if (expected != null && (actual == null || !BlueprintState.same(expected, actual))) {
                    complete = false;
                    continue;
                }
            }
            if (!change.same && !change.target.air()
                && !BlueprintParts.isMultipart(change.target.settings)
                && take(change.target.material, 1) == 0) continue;
            NBTTagCompound settings = fit(
                change.target.settings,
                change.same ? change.old.settings : new NBTTagCompound());
            if (BlueprintParts.isMultipart(settings) && settings.getTagList("parts", 10)
                .tagCount() == 0) continue;
            BlueprintData.Cell target = new BlueprintData.Cell(
                change.target.relative,
                change.target.block,
                change.target.meta,
                change.target.material,
                settings);
            changes.add(new BlueprintPlan.Change(change.position, target, change.old, change.same));
            destinations.put(change.position, target);
        }
        recount();
    }

    void recount() {
        bill.entries.clear();
        returns.entries.clear();
        for (BlueprintPlan.Change change : changes) BlueprintPlan.account(change, bill, returns);
    }

    private int take(ItemStack item, int count) {
        if (item == null || count <= 0) return 0;
        for (BlueprintBill.Entry entry : budget.entries) if (BlueprintState.matches(item, entry.item)) {
            int supplied = Math.min(count, entry.required);
            entry.required -= supplied;
            return supplied;
        }
        return 0;
    }

    private ItemStack fitItem(ItemStack wanted, ItemStack existing) {
        if (wanted == null) return null;
        int retained = BlueprintState.matches(wanted, existing) ? Math.min(wanted.stackSize, existing.stackSize) : 0;
        int supplied = take(wanted, wanted.stackSize - retained);
        if (retained + supplied == 0) return ItemStack.copyItemStack(existing);
        ItemStack result = BlueprintItems.canonical(wanted);
        result.stackSize = retained + supplied;
        return result;
    }

    private NBTTagCompound fit(NBTTagCompound wanted, NBTTagCompound existing) {
        NBTTagCompound result = (NBTTagCompound) wanted.copy();
        Map<Integer, NBTTagCompound> oldParts = BlueprintParts.parts(existing);
        NBTTagList parts = new NBTTagList();
        for (Map.Entry<Integer, NBTTagCompound> part : BlueprintParts.parts(wanted)
            .entrySet()) {
            NBTTagCompound old = oldParts.get(part.getKey());
            ItemStack need = BlueprintState.readItem(
                part.getValue()
                    .getCompoundTag("material"));
            ItemStack have = old == null ? null : BlueprintState.readItem(old.getCompoundTag("material"));
            if (!BlueprintState.matches(need, have) && take(need, 1) == 0) {
                if (old != null) parts.appendTag(old.copy());
                continue;
            }
            NBTTagCompound next = (NBTTagCompound) part.getValue()
                .copy();
            next.setTag(
                "settings",
                fit(
                    next.getCompoundTag("settings"),
                    old == null ? new NBTTagCompound() : old.getCompoundTag("settings")));
            parts.appendTag(next);
        }
        if (wanted.hasKey("parts")) result.setTag("parts", parts);
        NBTTagList facades = new NBTTagList();
        Map<Integer, NBTTagCompound> oldFacades = BlueprintParts.facades(existing);
        for (Map.Entry<Integer, NBTTagCompound> facade : BlueprintParts.facades(wanted)
            .entrySet()) {
            NBTTagCompound old = oldFacades.get(facade.getKey());
            ItemStack need = BlueprintState.readItem(facade.getValue());
            if (old != null && BlueprintState.matches(need, BlueprintState.readItem(old)) || take(need, 1) > 0)
                facades.appendTag(
                    facade.getValue()
                        .copy());
            else if (old != null) facades.appendTag(old.copy());
        }
        if (wanted.hasKey("facades")) result.setTag("facades", facades);
        Map<String, ItemStack> oldSlots = BlueprintReconciliation.slots(existing);
        NBTTagList groups = result.getTagList("inventories", 10);
        for (int i = 0; i < groups.tagCount(); i++) {
            NBTTagCompound group = groups.getCompoundTagAt(i);
            NBTTagList slots = group.getTagList("slots", 10);
            for (int j = 0; j < slots.tagCount(); j++) {
                NBTTagCompound slot = slots.getCompoundTagAt(j);
                ItemStack next = fitItem(
                    BlueprintState.item(slot),
                    oldSlots.get("inventory:" + group.getString("name") + ":" + slot.getInteger("slot")));
                if (next == null) slot.removeTag("item");
                else slot.setTag("item", BlueprintState.writeItem(next));
            }
        }
        // Covers are paid independently; if a replacement is unavailable, keep that side's existing cover.
        NBTTagList coverItems = new NBTTagList(), covers = new NBTTagList();
        NBTTagList wantedItems = wanted.getTagList("coverItems", 10);
        for (int i = 0; i < wantedItems.tagCount(); i++) {
            NBTTagCompound entry = wantedItems.getCompoundTagAt(i);
            int side = entry.getInteger("side");
            NBTTagCompound old = find(existing.getTagList("coverItems", 10), "side", side);
            ItemStack need = ItemStack.loadItemStackFromNBT(entry);
            boolean useWanted = old != null && BlueprintState.matches(need, ItemStack.loadItemStackFromNBT(old))
                || take(need, 1) > 0;
            NBTTagCompound selected = useWanted ? entry : old;
            if (selected == null) continue;
            coverItems.appendTag(selected.copy());
            int inverse = BlueprintRotation.inverse(rotation);
            int savedSide = useWanted ? BlueprintGeometry.facing(side, inverse) : side;
            NBTTagCompound state = find((useWanted ? wanted : existing).getTagList("covers", 10), "s", savedSide);
            if (state != null) {
                state = (NBTTagCompound) state.copy();
                state.setByte("s", (byte) BlueprintGeometry.facing(side, inverse));
                covers.appendTag(state);
            }
        }
        if (wanted.hasKey("coverItems")) result.setTag("coverItems", coverItems);
        if (wanted.hasKey("covers")) result.setTag("covers", covers);
        return result;
    }

    private static NBTTagCompound find(NBTTagList list, String key, int side) {
        for (int i = 0; i < list.tagCount(); i++) if (list.getCompoundTagAt(i)
            .getInteger(key) == side) return list.getCompoundTagAt(i);
        return null;
    }
}
