package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.item.ItemStack;

import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.util.ItemStackPredicate;
import com.gtnewhorizon.structurelib.util.ItemStackPredicate.NBTMode;

/** Resolves registered alternatives from existing material sources without changing their configured order. */
public final class UpgradeMaterials {

    private final List<ItemStack> options;
    private final List<ItemStack> replacements;
    private final int required;
    public final int available;

    private UpgradeMaterials(List<ItemStack> options, List<ItemStack> replacements, int required) {
        this.options = options;
        this.replacements = replacements;
        this.required = required;
        available = replacements.size();
    }

    public static UpgradeMaterials preview(List<ItemStack> options, int required, boolean creative,
        Supplier<IItemSource> source) {
        if (required < 0) throw new IllegalArgumentException("Negative material requirement");
        List<ItemStack> normalized = normalize(options);
        if (creative) {
            List<ItemStack> replacements = new ArrayList<>();
            if (!normalized.isEmpty()) {
                for (int i = 0; i < required; i++) replacements.add(
                    normalized.get(0)
                        .copy());
            }
            return new UpgradeMaterials(normalized, replacements, required);
        }
        if (normalized.isEmpty() || required == 0) return fromStock(normalized, Collections.emptyMap(), required);
        return fromStock(
            normalized,
            source.get()
                .take(filter(normalized), true, required),
            required);
    }

    /** Client HUD can inspect the synchronized inventory; remote material sources are resolved by the server. */
    public static UpgradeMaterials fromInventory(List<ItemStack> options, Iterable<ItemStack> inventory, int required) {
        Map<ItemStack, Integer> stock = new LinkedHashMap<>();
        for (ItemStack stack : inventory) {
            if (stack != null && stack.stackSize > 0) stock.merge(stack, stack.stackSize, Integer::sum);
        }
        return fromStock(normalize(options), stock, required);
    }

    static UpgradeMaterials fromStock(List<ItemStack> options, Map<ItemStack, Integer> stock, int required) {
        if (required < 0) throw new IllegalArgumentException("Negative material requirement");
        List<ItemStack> normalized = normalize(options);
        List<ItemStack> replacements = new ArrayList<>();
        for (ItemStack option : normalized) {
            Predicate<ItemStack> predicate = materialFilter(option);
            for (Map.Entry<ItemStack, Integer> entry : stock.entrySet()) {
                if (entry.getValue() == null || entry.getValue() <= 0 || !predicate.test(entry.getKey())) continue;
                int amount = Math.min(entry.getValue(), required - replacements.size());
                for (int i = 0; i < amount; i++) replacements.add(option.copy());
                if (replacements.size() == required) break;
            }
            if (replacements.size() == required) break;
        }
        return new UpgradeMaterials(normalized, replacements, required);
    }

    private static List<ItemStack> normalize(List<ItemStack> options) {
        List<ItemStack> normalized = new ArrayList<>();
        for (ItemStack stack : options) {
            if (stack == null || stack.getItem() == null) continue;
            ItemStack unit = stack.copy();
            unit.stackSize = 1;
            if (normalized.stream()
                .noneMatch(existing -> ItemStack.areItemStacksEqual(existing, unit))) {
                normalized.add(unit);
            }
        }
        return normalized;
    }

    private static Predicate<ItemStack> filter(List<ItemStack> options) {
        List<Predicate<ItemStack>> predicates = new ArrayList<>();
        for (ItemStack option : options) predicates.add(materialFilter(option));
        return stack -> stack != null && predicates.stream()
            .anyMatch(predicate -> predicate.test(stack));
    }

    public ItemStack displayTarget() {
        if (!replacements.isEmpty()) return replacements.get(0)
            .copy();
        return options.isEmpty() ? null
            : options.get(0)
                .copy();
    }

    public ItemStack replacement(int index) {
        // Incomplete plans remain inspectable, but take() refuses them before any world replacement.
        return index < replacements.size() ? replacements.get(index)
            .copy() : displayTarget();
    }

    public List<ItemStack> summary() {
        List<ItemStack> summary = new ArrayList<>();
        for (ItemStack unit : replacements) {
            ItemStack existing = null;
            for (ItemStack candidate : summary) {
                if (materialFilter(unit).test(candidate)) {
                    existing = candidate;
                    break;
                }
            }
            if (existing == null) summary.add(unit.copy());
            else existing.stackSize++;
        }
        return summary;
    }

    public boolean sameSelection(UpgradeMaterials other) {
        if (required != other.required || replacements.size() != other.replacements.size()) return false;
        if (!ItemStack.areItemStacksEqual(displayTarget(), other.displayTarget())) return false;
        for (int i = 0; i < replacements.size(); i++) {
            if (!ItemStack.areItemStacksEqual(replacements.get(i), other.replacements.get(i))) return false;
        }
        return true;
    }

    /** Record each extraction immediately, so a later failure can refund the exact variant already consumed. */
    public int take(IItemSource source, Consumer<ItemStack> record) {
        if (available != required) return 0;
        for (ItemStack material : summary()) {
            Predicate<ItemStack> predicate = materialFilter(material);
            Map<ItemStack, Integer> simulated = source.take(predicate, true, material.stackSize);
            if (matchingCount(simulated, predicate) < material.stackSize) return 0;
        }
        int taken = 0;
        for (ItemStack unit : replacements) {
            Predicate<ItemStack> predicate = materialFilter(unit);
            Map<ItemStack, Integer> extracted = source.take(predicate, false, 1);
            for (Map.Entry<ItemStack, Integer> entry : extracted.entrySet()) {
                if (entry.getValue() == null || entry.getValue() <= 0) continue;
                ItemStack stack = entry.getKey()
                    .copy();
                stack.stackSize = entry.getValue();
                record.accept(stack);
            }
            int amount = matchingCount(extracted, predicate);
            if (amount > 1) throw new IllegalStateException("Material source exceeded extraction request");
            if (amount == 0) break;
            taken += amount;
        }
        return taken;
    }

    private static int matchingCount(Map<ItemStack, Integer> extracted, Predicate<ItemStack> predicate) {
        int count = 0;
        for (Map.Entry<ItemStack, Integer> entry : extracted.entrySet()) {
            if (entry.getValue() == null || entry.getValue() <= 0) continue;
            if (entry.getKey() == null || !predicate.test(entry.getKey())) {
                throw new IllegalStateException("Material source returned a different item");
            }
            count += entry.getValue();
        }
        return count;
    }

    private static Predicate<ItemStack> materialFilter(ItemStack target) {
        return ItemStackPredicate.from(target, NBTMode.EXACT);
    }
}
