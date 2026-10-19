package dev.gtnh.factoryautomation.ae.terminal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidStack;

import dev.gtnh.factoryautomation.ae.pattern.PatternRecipe;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;

/**
 * Client sends a stable reference; only the server registry supplies machine rules, catalysts and native recipe data.
 */
public final class RecipeReference {

    private RecipeReference() {}

    public static NBTTagCompound of(RecipeMap<?> map, GTRecipe recipe) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("map", map.unlocalizedName);
        tag.setString("recipe", fingerprint(recipe));
        return tag;
    }

    public static PatternRecipe resolve(NBTTagCompound ref) throws ReflectiveOperationException {
        RecipeMap<?> map = RecipeMap.ALL_RECIPE_MAPS.get(ref.getString("map"));
        String id = ref.getString("recipe");
        if (map == null || !id.matches("[0-9a-f]{64}")) throw new PatternRecipe.Failure("recipe_expired");
        GTRecipe found = null;
        boolean inactive = false;
        for (GTRecipe recipe : map.getAllRecipes()) if (id.equals(fingerprint(recipe))) {
            if (!recipe.mEnabled || recipe.mFakeRecipe) {
                inactive = true;
                continue;
            }
            if (found != null) {
                if (!equivalent(found, recipe)) throw new PatternRecipe.Failure("recipe_ambiguous");
                continue;
            }
            found = recipe;
        }
        if (found == null) throw new PatternRecipe.Failure(inactive ? "unsupported_auto_recipe" : "recipe_expired");
        for (int i = 0; i < found.mOutputs.length; i++)
            if (found.mOutputs[i] != null && found.mOutputs[i].stackSize > 0 && found.getOutputChance(i) == 10000)
                return PatternRecipe.of(found, map.unlocalizedName, found.mOutputs[i]);
        for (int i = 0; i < found.mFluidOutputs.length; i++)
            if (found.mFluidOutputs[i] != null && found.mFluidOutputs[i].amount > 0
                && found.getFluidOutputChance(i) == 10000)
                return PatternRecipe.of(found, map.unlocalizedName, null, found.mFluidOutputs[i]);
        throw new PatternRecipe.Failure("random_recipe_output");
    }

    /** Same fingerprint is insufficient for opaque addon metadata; only proven equivalent duplicates may merge. */
    private static boolean equivalent(GTRecipe one, GTRecipe two) {
        if (one == two) return true;
        // Subclasses can carry extra processing rules outside GTRecipe's data fields.
        if (one.getClass() != GTRecipe.class || two.getClass() != GTRecipe.class
            || one.mNeedsEmptyOutput != two.mNeedsEmptyOutput
            || one.mCanBeBuffered != two.mCanBeBuffered
            || !sameValue(one.mSpecialItems, two.mSpecialItems)
            || !sameValue(one.mAltFluidInputs, two.mAltFluidInputs)) return false;
        Map<Object, Object> metadata = new HashMap<>();
        for (var entry : two.getMetadataStorage()
            .getEntries()) metadata.put(entry.getKey(), entry.getValue());
        if (one.getMetadataStorage()
            .getEntries()
            .size() != metadata.size()) return false;
        for (var entry : one.getMetadataStorage()
            .getEntries())
            if (!metadata.containsKey(entry.getKey()) || !sameValue(entry.getValue(), metadata.get(entry.getKey())))
                return false;
        return true;
    }

    private static boolean sameValue(Object one, Object two) {
        if (one == two) return true;
        if (one == null || two == null) return false;
        if (one instanceof ItemStack item)
            return two instanceof ItemStack other && ItemStack.areItemStacksEqual(item, other);
        if (one instanceof FluidStack fluid)
            return two instanceof FluidStack other && fluid.amount == other.amount && fluid.isFluidEqual(other);
        if (one.getClass()
            .isArray()) {
            if (!two.getClass()
                .isArray()) return false;
            int length = java.lang.reflect.Array.getLength(one);
            if (length != java.lang.reflect.Array.getLength(two)) return false;
            for (int i = 0; i < length; i++)
                if (!sameValue(java.lang.reflect.Array.get(one, i), java.lang.reflect.Array.get(two, i))) return false;
            return true;
        }
        if (one instanceof Iterable<?>items) {
            if (!(two instanceof Iterable<?>others)) return false;
            Iterator<?> left = items.iterator(), right = others.iterator();
            while (left.hasNext() && right.hasNext()) if (!sameValue(left.next(), right.next())) return false;
            return !left.hasNext() && !right.hasNext();
        }
        return Objects.equals(one, two);
    }

    public static String fingerprint(GTRecipe recipe) {
        StringBuilder value = new StringBuilder();
        append(value, recipe.mInputs);
        append(value, recipe.mOutputs);
        append(value, recipe.mFluidInputs);
        append(value, recipe.mFluidOutputs);
        append(value, recipe.mEUt);
        append(value, recipe.mDuration);
        append(value, recipe.mSpecialValue);
        append(value, recipe.mSpecialItems);
        append(value, recipe.isNBTSensitive);
        for (int i = 0; i < recipe.mInputs.length; i++) append(value, recipe.getInputChance(i));
        for (int i = 0; i < recipe.mFluidInputs.length; i++) append(value, recipe.getFluidInputChance(i));
        for (int i = 0; i < recipe.mOutputs.length; i++) append(value, recipe.getOutputChance(i));
        for (int i = 0; i < recipe.mFluidOutputs.length; i++) append(value, recipe.getFluidOutputChance(i));
        TreeMap<String, Object> metadata = new TreeMap<>();
        for (var entry : recipe.getMetadataStorage()
            .getEntries())
            metadata.put(
                entry.getKey()
                    .toString(),
                entry.getValue());
        metadata.forEach((key, item) -> {
            append(value, key);
            append(value, item);
        });
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(
                    value.toString()
                        .getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append("0123456789abcdef".charAt((b & 255) >>> 4))
                .append("0123456789abcdef".charAt(b & 15));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void append(StringBuilder out, Object value) {
        if (value == null) {
            out.append("null;");
            return;
        }
        if (value instanceof ItemStack item) {
            append(out, ItemStackRegistry.name(item));
            append(out, item.getItemDamage());
            append(out, item.stackSize);
            append(out, item.getTagCompound());
        } else if (value instanceof FluidStack fluid) {
            append(
                out,
                fluid.getFluid()
                    .getName());
            append(out, fluid.amount);
            append(out, fluid.tag);
        } else if (value instanceof NBTTagCompound tag) {
            out.append('{');
            TreeSet<String> keys = new TreeSet<>();
            for (Object key : tag.func_150296_c()) keys.add((String) key);
            for (String key : keys) {
                append(out, key);
                append(out, tag.getTag(key));
            }
            out.append('}');
        } else if (value instanceof NBTTagList list) {
            NBTTagList copy = (NBTTagList) list.copy();
            out.append('[');
            while (copy.tagCount() > 0) append(out, copy.removeTag(0));
            out.append(']');
        } else if (value.getClass()
            .isArray()) {
                out.append('[');
                for (int i = 0; i < java.lang.reflect.Array.getLength(value); i++)
                    append(out, java.lang.reflect.Array.get(value, i));
                out.append(']');
            } else if (value instanceof Iterable<?>list) {
                out.append('[');
                for (Object item : list) append(out, item);
                out.append(']');
            } else if (value instanceof Number || value instanceof String
                || value instanceof Boolean
                || value instanceof Enum<?>
                || value instanceof NBTBase) {
                    String text = value.getClass()
                        .getName() + ":"
                        + value;
                    out.append(text.length())
                        .append(':')
                        .append(text);
                } else {
                    // Opaque addon metadata is resolved on the server; indistinguishable recipes are rejected as
                    // ambiguous.
                    append(
                        out,
                        value.getClass()
                            .getName());
                }
    }

    private static final class ItemStackRegistry {

        static String name(ItemStack item) {
            return String.valueOf(net.minecraft.item.Item.itemRegistry.getNameForObject(item.getItem()));
        }
    }
}
