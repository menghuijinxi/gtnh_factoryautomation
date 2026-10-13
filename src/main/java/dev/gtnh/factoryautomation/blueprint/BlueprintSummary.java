package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.StatCollector;

public final class BlueprintSummary {

    private BlueprintSummary() {}

    public static NBTTagCompound create(BlueprintPlan plan, int window, String status) {
        if (plan.removing()) return removal(plan, window, status);
        BlueprintBuild build = new BlueprintBuild(plan);
        int kept = plan.excluded + plan.changes.size() - build.changes.size(), removed = 0, replaced = 0, added = 0;
        for (BlueprintPlan.Change change : build.changes) {
            if (change.same) kept++;
            else if (change.target.air()) removed++;
            else if (change.old.air()) added++;
            else replaced++;
        }
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("window", window);
        tag.setString("blueprint", plan.data.id);
        tag.setString("name", plan.data.name);
        tag.setIntArray("origin", new int[] { plan.origin.x, plan.origin.y, plan.origin.z });
        tag.setInteger("rotation", plan.rotation);
        tag.setInteger("kept", kept);
        tag.setInteger("removed", removed);
        tag.setInteger("replaced", replaced);
        tag.setInteger("added", added);
        tag.setInteger("missing", plan.bill.missing());
        tag.setBoolean("ready", status.isEmpty() && !build.changes.isEmpty());
        tag.setString("status", status);
        NBTTagList rows = new NBTTagList();
        appendSelection(rows, plan.selection, plan.bill, plan.changes);
        for (BlueprintBill.Entry entry : plan.bill.entries) {
            if (plan.selection.groups.stream()
                .anyMatch(group -> !group.air && BlueprintState.matches(group.item, entry.item))) continue;
            NBTTagCompound row = row(0, entry.item, null, entry.required);
            row.setInteger("available", entry.available);
            rows.appendTag(row);
        }
        Map<String, NBTTagCompound> changes = new LinkedHashMap<>();
        for (BlueprintPlan.Change change : build.changes) {
            if (BlueprintParts.isMultipart(change.old.settings)) {
                Map<Integer, NBTTagCompound> targets = BlueprintParts.parts(change.target.settings);
                for (Map.Entry<Integer, NBTTagCompound> part : BlueprintParts.parts(change.old.settings)
                    .entrySet()) {
                    ItemStack old = BlueprintState.readItem(
                        part.getValue()
                            .getCompoundTag("material"));
                    NBTTagCompound next = targets.get(part.getKey());
                    ItemStack target = next == null ? null : BlueprintState.readItem(next.getCompoundTag("material"));
                    if (!BlueprintState.matches(old, target)) addChange(
                        changes,
                        target == null ? 1 : 2,
                        old,
                        target,
                        plan.selection.group(change.target.relative));
                }
                continue;
            }
            if (change.same || change.old.air()) continue;
            int kind = change.target.air() ? 1 : 2;
            addChange(
                changes,
                kind,
                change.old.material,
                change.target.material,
                plan.selection.group(change.target.relative));
        }
        for (NBTTagCompound row : changes.values()) rows.appendTag(row);
        for (BlueprintBill.Entry entry : build.returns.entries)
            rows.appendTag(row(3, entry.item, null, entry.required));
        tag.setTag("rows", rows);
        return tag;
    }

    private static NBTTagCompound removal(BlueprintPlan plan, int window, String status) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("window", window);
        tag.setString("name", plan.data.name);
        tag.setString("operation", plan.operation.key());
        tag.setInteger("kept", plan.excluded);
        tag.setInteger("removed", plan.removed);
        tag.setBoolean("ready", status.isEmpty() && !plan.changes.isEmpty());
        tag.setString("status", status);
        NBTTagList rows = new NBTTagList();
        for (BlueprintSelection.Group group : plan.selection.groups) {
            NBTTagCompound row = row(group.peripheral ? 4 : 0, group.item, null, group.count);
            row.setInteger("positions", group.count);
            row.setInteger("selection", group.id);
            row.setBoolean("selectable", true);
            row.setBoolean("checked", plan.selection.selected(group.id));
            rows.appendTag(row);
            NBTTagCompound removed = (NBTTagCompound) row.copy();
            removed.setInteger("kind", 1);
            rows.appendTag(removed);
        }
        for (BlueprintBill.Entry entry : plan.returns.entries) rows.appendTag(row(3, entry.item, null, entry.required));
        tag.setTag("rows", rows);
        return tag;
    }

    public static void appendSelection(NBTTagList rows, BlueprintSelection selection, BlueprintBill bill) {
        appendSelection(rows, selection, bill, java.util.Collections.emptyList());
    }

    private static void appendSelection(NBTTagList rows, BlueprintSelection selection, BlueprintBill bill,
        List<BlueprintPlan.Change> changes) {
        Map<Integer, BlueprintBill> grouped = new LinkedHashMap<>();
        Map<NBTTagCompound, Integer> available = new LinkedHashMap<>();
        if (bill != null) for (BlueprintBill.Entry entry : bill.entries)
            available.put(BlueprintState.writeItem(entry.item), entry.available);
        for (BlueprintPlan.Change change : changes) {
            int group = selection.group(change.target.relative);
            BlueprintPlan
                .account(change, grouped.computeIfAbsent(group, ignored -> new BlueprintBill()), new BlueprintBill());
        }
        for (BlueprintSelection.Group group : selection.groups) {
            NBTTagCompound row = row(group.peripheral ? 4 : 0, group.item, null, group.count);
            row.setInteger("selection", group.id);
            row.setBoolean("selectable", true);
            row.setBoolean("checked", selection.selected(group.id));
            row.setBoolean("air", group.air);
            row.setInteger("positions", group.count);
            row.setInteger("count", 0);
            BlueprintBill requirements = grouped.get(group.id);
            if (requirements != null && selection.selected(group.id))
                for (BlueprintBill.Entry entry : requirements.entries)
                    if (!group.air && BlueprintState.matches(group.item, entry.item)) {
                        NBTTagCompound key = BlueprintState.writeItem(entry.item);
                        int stock = available.getOrDefault(key, 0);
                        int amount = Math.min(stock, entry.required);
                        row.setInteger("count", entry.required);
                        row.setInteger("available", amount);
                        available.put(key, stock - amount);
                        break;
                    }
            rows.appendTag(row);
        }
    }

    private static void addChange(Map<String, NBTTagCompound> changes, int kind, ItemStack old, ItemStack target,
        int selection) {
        String key = kind + ":"
            + selection
            + ":"
            + BlueprintState.writeItem(old)
            + ":"
            + (target == null ? "" : BlueprintState.writeItem(target));
        NBTTagCompound existing = changes.get(key);
        if (existing == null) {
            NBTTagCompound row = row(kind, old, target, 1);
            row.setBoolean("selectable", true);
            row.setBoolean("checked", true);
            row.setInteger("selection", selection);
            row.setInteger("positions", 1);
            changes.put(key, row);
        } else {
            existing.setInteger("count", existing.getInteger("count") + 1);
            existing.setInteger("positions", existing.getInteger("count"));
        }
    }

    private static NBTTagCompound row(int kind, ItemStack item, ItemStack target, int count) {
        NBTTagCompound row = new NBTTagCompound();
        row.setInteger("kind", kind);
        row.setTag("item", BlueprintState.writeItem(item));
        if (target != null) row.setTag("target", BlueprintState.writeItem(target));
        row.setInteger("count", count);
        return row;
    }

    public static NBTTagCompound error(int window, RuntimeException failure) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("window", window);
        String[] message = failure.getMessage() == null ? new String[0]
            : failure.getMessage()
                .split("\\|", 2);
        tag.setString(
            "status",
            message.length > 0 && message[0].startsWith("factoryautomation.blueprint.") ? message[0]
                : "factoryautomation.blueprint.invalid");
        if (message.length == 2) tag.setString("position", message[1]);
        if (failure instanceof BlueprintFailure rejected) {
            NBTTagCompound details = rejected.details();
            tag.setTag("failure", details);
            tag.setString("position", details.getString("position"));
        }
        return tag;
    }

    private static Object[] reasonArguments(NBTTagCompound details) {
        NBTTagList list = details.getTagList("arguments", 8);
        Object[] args = new Object[list.tagCount()];
        for (int i = 0; i < args.length; i++) args[i] = list.getStringTagAt(i);
        return args;
    }

    public static String failureSubject(NBTTagCompound summary) {
        NBTTagCompound details = summary.getCompoundTag("failure");
        ItemStack item = ItemStack.loadItemStackFromNBT(details.getCompoundTag("item"));
        return item == null ? details.getString("fallback") : item.getDisplayName();
    }

    public static String failureReason(NBTTagCompound summary) {
        NBTTagCompound details = summary.getCompoundTag("failure");
        String reason = details.hasKey("reason")
            ? StatCollector.translateToLocalFormatted(details.getString("reason"), reasonArguments(details))
            : StatCollector.translateToLocal(summary.getString("status"));
        return details.hasKey("stage") ? StatCollector.translateToLocal(details.getString("stage")) + " · " + reason
            : reason;
    }

    public static String failureTitle(NBTTagCompound summary) {
        String subject = failureSubject(summary);
        return subject.isEmpty() ? summary.getString("position")
            : StatCollector.translateToLocalFormatted(
                "factoryautomation.blueprint.failure_object",
                subject,
                summary.getString("position"));
    }

    public static String errorText(NBTTagCompound summary) {
        String title = failureTitle(summary);
        return title.isEmpty() ? failureReason(summary) : title + " · " + failureReason(summary);
    }

    public static List<IChatComponent> chatMessages(RuntimeException failure) {
        NBTTagCompound summary = error(-1, failure);
        NBTTagCompound details = summary.getCompoundTag("failure");
        List<IChatComponent> lines = new ArrayList<>();
        if (details.hasKey("reason")) {
            ItemStack item = ItemStack.loadItemStackFromNBT(details.getCompoundTag("item"));
            IChatComponent subject = new ChatComponentText(failureSubject(summary));
            if (item != null && !item.hasDisplayName()) {
                String key = item.getUnlocalizedName() + ".name";
                if (StatCollector.canTranslate(key)) subject = new ChatComponentTranslation(key);
            }
            lines.add(
                new ChatComponentTranslation(
                    "factoryautomation.blueprint.failure_object",
                    subject,
                    summary.getString("position")));
            if (details.hasKey("stage")) lines.add(new ChatComponentTranslation(details.getString("stage")));
            lines.add(new ChatComponentTranslation(details.getString("reason"), reasonArguments(details)));
        } else {
            lines.add(new ChatComponentTranslation(summary.getString("status")));
            if (summary.hasKey("position")) lines.add(new ChatComponentText(summary.getString("position")));
        }
        return lines;
    }
}
