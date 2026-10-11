package dev.gtnh.factoryautomation.blueprint;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/** Compare physical slots, including excess slots exposed by an expansion card on the existing machine. */
public final class BlueprintReconciliation {

    private BlueprintReconciliation() {}

    public static void compare(NBTTagCompound wanted, NBTTagCompound existing, BlueprintBill required,
        BlueprintBill returned) {
        Map<String, ItemStack> target = slots(wanted);
        Map<String, ItemStack> current = slots(existing);
        for (Map.Entry<String, ItemStack> slot : target.entrySet()) {
            ItemStack need = slot.getValue();
            ItemStack have = current.remove(slot.getKey());
            int retained = BlueprintState.matches(need, have) ? Math.min(need.stackSize, have.stackSize) : 0;
            if (need != null) required.add(need, need.stackSize - retained);
            if (have != null) returned.add(have, have.stackSize - retained);
        }
        for (ItemStack item : current.values()) if (item != null) returned.add(item, item.stackSize);
    }

    private static Map<String, ItemStack> slots(NBTTagCompound settings) {
        Map<String, ItemStack> items = new LinkedHashMap<>();
        NBTTagList parts = settings.getTagList("parts", 10);
        for (int i = 0; i < parts.tagCount(); i++) {
            NBTTagCompound part = parts.getCompoundTagAt(i);
            String prefix = "part:" + part.getInteger("side") + ":";
            items.put(prefix + "material", BlueprintState.readItem(part.getCompoundTag("material")));
            for (Map.Entry<String, ItemStack> entry : slots(part.getCompoundTag("settings")).entrySet())
                items.put(prefix + entry.getKey(), entry.getValue());
        }
        NBTTagList facades = settings.getTagList("facades", 10);
        for (int i = 0; i < facades.tagCount(); i++) {
            NBTTagCompound facade = facades.getCompoundTagAt(i);
            items.put("facade:" + facade.getInteger("side"), BlueprintState.readItem(facade));
        }
        NBTTagList groups = settings.getTagList("inventories", 10);
        for (int i = 0; i < groups.tagCount(); i++) {
            NBTTagCompound group = groups.getCompoundTagAt(i);
            NBTTagList slots = group.getTagList("slots", 10);
            for (int j = 0; j < slots.tagCount(); j++) {
                NBTTagCompound slot = slots.getCompoundTagAt(j);
                items.put(
                    "inventory:" + group.getString("name") + ":" + slot.getInteger("slot"),
                    BlueprintState.item(slot));
            }
        }
        NBTTagList covers = settings.getTagList("coverItems", 10);
        for (int i = 0; i < covers.tagCount(); i++) {
            NBTTagCompound cover = covers.getCompoundTagAt(i);
            items.put("cover:" + cover.getInteger("side"), ItemStack.loadItemStackFromNBT(cover));
        }
        return items;
    }
}
