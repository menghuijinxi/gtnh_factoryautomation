package dev.gtnh.factoryautomation.blueprint;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

public final class BlueprintSummary {

    private BlueprintSummary() {}

    public static NBTTagCompound create(BlueprintPlan plan, int window, String status) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("window", window);
        tag.setString("blueprint", plan.data.id);
        tag.setString("name", plan.data.name);
        tag.setIntArray("origin", new int[] { plan.origin.x, plan.origin.y, plan.origin.z });
        tag.setInteger("rotation", plan.rotation);
        tag.setInteger("kept", plan.kept);
        tag.setInteger("removed", plan.removed);
        tag.setInteger("replaced", plan.replaced);
        tag.setInteger("added", plan.added);
        tag.setInteger("missing", plan.bill.missing());
        tag.setBoolean("ready", plan.bill.sufficient() && status.isEmpty());
        tag.setString("status", status);
        NBTTagList rows = new NBTTagList();
        for (BlueprintBill.Entry entry : plan.bill.entries) {
            NBTTagCompound row = row(0, entry.item, null, entry.required);
            row.setInteger("available", entry.available);
            rows.appendTag(row);
        }
        Map<String, NBTTagCompound> changes = new LinkedHashMap<>();
        for (BlueprintPlan.Change change : plan.changes) {
            if (BlueprintParts.isMultipart(change.old.settings)) {
                Map<Integer, NBTTagCompound> targets = BlueprintParts.parts(change.target.settings);
                for (Map.Entry<Integer, NBTTagCompound> part : BlueprintParts.parts(change.old.settings)
                    .entrySet()) {
                    ItemStack old = BlueprintState.readItem(
                        part.getValue()
                            .getCompoundTag("material"));
                    NBTTagCompound next = targets.get(part.getKey());
                    ItemStack target = next == null ? null : BlueprintState.readItem(next.getCompoundTag("material"));
                    if (!BlueprintState.matches(old, target)) addChange(changes, target == null ? 1 : 2, old, target);
                }
                continue;
            }
            if (change.same || change.old.air()) continue;
            int kind = change.target.air() ? 1 : 2;
            addChange(changes, kind, change.old.material, change.target.material);
        }
        for (NBTTagCompound row : changes.values()) rows.appendTag(row);
        for (BlueprintBill.Entry entry : plan.returns.entries) rows.appendTag(row(3, entry.item, null, entry.required));
        tag.setTag("rows", rows);
        return tag;
    }

    private static void addChange(Map<String, NBTTagCompound> changes, int kind, ItemStack old, ItemStack target) {
        String key = kind + ":"
            + BlueprintState.writeItem(old)
            + ":"
            + (target == null ? "" : BlueprintState.writeItem(target));
        NBTTagCompound existing = changes.get(key);
        if (existing == null) changes.put(key, row(kind, old, target, 1));
        else existing.setInteger("count", existing.getInteger("count") + 1);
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
        return tag;
    }
}
