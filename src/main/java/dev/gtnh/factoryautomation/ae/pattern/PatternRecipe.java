package dev.gtnh.factoryautomation.ae.pattern;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.ShapedRecipes;
import net.minecraft.item.crafting.ShapelessRecipes;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;

import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** Native recipe input for both web actions and future in-game requests. No HTTP or JSON dependencies. */
public final class PatternRecipe {

    public enum Kind {
        CRAFTING,
        MACHINE,
        ARCANE
    }

    public final Kind kind;
    public final Object nativeRecipe;
    public final RecipeMap<?> map;
    public final ItemStack goal;
    public final FluidStack fluidGoal;
    public final Object[] ingredients;
    public final int width;
    public final List<ItemStack> catalysts = new ArrayList<>();
    public IAEStack<?>[] inputs, outputs;
    public ItemStack[] grid;
    private long multiplier = 1;
    private IAEStack<?>[] draftInputs, draftOutputs;
    public boolean substitute;
    public boolean beSubstitute = true;
    /** Optional server verified origin carried by the in-game terminal's encoded patterns. */
    public net.minecraft.nbt.NBTTagCompound terminalReference;

    /** Keep the player's ghost-slot edits; prepare still reads catalysts and machine constraints from the registry. */
    public PatternRecipe withDraft(IAEStack<?>[] in, IAEStack<?>[] out) {
        if (kind != Kind.MACHINE) throw new Failure("pattern_amount_processing_only");
        draftInputs = PatternAmounts.scale(
            java.util.Arrays.stream(in)
                .filter(java.util.Objects::nonNull)
                .toArray(IAEStack<?>[]::new),
            1,
            1);
        draftOutputs = PatternAmounts.scale(
            java.util.Arrays.stream(out)
                .filter(java.util.Objects::nonNull)
                .toArray(IAEStack<?>[]::new),
            1,
            1);
        return this;
    }

    public static PatternRecipe craftingGrid(ItemStack[] grid, net.minecraft.world.World world) {
        net.minecraft.inventory.InventoryCrafting matrix = new net.minecraft.inventory.InventoryCrafting(
            new appeng.container.ContainerNull(),
            3,
            3);
        for (int i = 0; i < 9; i++) matrix.setInventorySlotContents(i, grid[i] == null ? null : grid[i].copy());
        ItemStack result = net.minecraft.item.crafting.CraftingManager.getInstance()
            .findMatchingRecipe(matrix, world);
        if (result == null) throw new Failure("invalid_pattern");
        return new PatternRecipe(Kind.CRAFTING, null, null, result, grid, 3);
    }

    public PatternRecipe withMultiplier(long value) {
        if (value <= 0) throw new Failure("invalid_pattern_multiplier");
        if (kind != Kind.MACHINE && value != 1) throw new Failure("pattern_amount_processing_only");
        multiplier = value;
        return this;
    }

    private PatternRecipe(Kind kind, Object recipe, RecipeMap<?> map, ItemStack goal, Object[] ingredients, int width) {
        this(kind, recipe, map, goal, null, ingredients, width);
    }

    private PatternRecipe(Kind kind, Object recipe, RecipeMap<?> map, ItemStack goal, FluidStack fluidGoal,
        Object[] ingredients, int width) {
        this.kind = kind;
        this.nativeRecipe = recipe;
        this.map = map;
        this.goal = goal == null ? null : goal.copy();
        this.fluidGoal = fluidGoal == null ? null : fluidGoal.copy();
        this.ingredients = ingredients;
        this.width = width;
    }

    public static PatternRecipe of(Object recipe, String mapId, ItemStack goal) throws ReflectiveOperationException {
        return of(recipe, mapId, goal, null);
    }

    public static PatternRecipe of(Object recipe, String mapId, ItemStack goal, FluidStack fluidGoal)
        throws ReflectiveOperationException {
        if ((goal == null) == (fluidGoal == null)
            || (fluidGoal != null && (fluidGoal.getFluid() == null || fluidGoal.amount <= 0)))
            throw new Failure("unsupported_auto_recipe");
        if (recipe instanceof GTRecipe gt) {
            RecipeMap<?> map = RecipeMap.ALL_RECIPE_MAPS.get(mapId);
            if (map == null || !map.getAllRecipes()
                .contains(gt)) throw new Failure("recipe_expired");
            if (gt.mFakeRecipe || !gt.mEnabled) throw new Failure("unsupported_auto_recipe");
            return new PatternRecipe(Kind.MACHINE, gt, map, goal, fluidGoal, gt.mInputs, 0);
        }
        if (fluidGoal != null) throw new Failure("unsupported_auto_recipe");
        Object[] in;
        int width = 0;
        if (recipe instanceof ShapedRecipes shaped) {
            in = shaped.recipeItems;
            width = shaped.recipeWidth;
        } else if (recipe instanceof ShapelessRecipes shapeless) in = shapeless.recipeItems.toArray();
        else if (recipe instanceof ShapedOreRecipe shaped) {
            in = shaped.getInput();
            java.lang.reflect.Field field = ShapedOreRecipe.class.getDeclaredField("width");
            field.setAccessible(true);
            width = field.getInt(shaped);
        } else if (recipe instanceof ShapelessOreRecipe shapeless) in = shapeless.getInput()
            .toArray();
        else if (recipe != null && recipe.getClass()
            .getName()
            .startsWith("thaumcraft.api.crafting.")) {
                Object value = recipe.getClass()
                    .getMethod("getInput")
                    .invoke(recipe);
                in = value instanceof List ? ((List<?>) value).toArray() : (Object[]) value;
                if (recipe.getClass()
                    .getName()
                    .endsWith(".ShapedArcaneRecipe"))
                    width = recipe.getClass()
                        .getField("width")
                        .getInt(recipe);
                return new PatternRecipe(Kind.ARCANE, recipe, null, goal, in, width);
            } else throw new Failure("unsupported_auto_recipe");
        if (!(recipe instanceof IRecipe)) throw new Failure("unsupported_auto_recipe");
        return new PatternRecipe(Kind.CRAFTING, recipe, null, goal, in, width);
    }

    /** Choose exact ore-dictionary representatives, preferring materials already stored in this network. */
    public void prepare(List<IAEItemStack> stored) {
        catalysts.clear();
        List<IAEStack<?>> in = new ArrayList<>(), out = new ArrayList<>();
        if (kind != Kind.MACHINE && (ingredients.length > 9 || width > 3)) throw new Failure("invalid_pattern");
        grid = new ItemStack[9];
        for (int i = 0; i < ingredients.length; i++) {
            Object raw = ingredients[i];
            if (raw == null) continue;
            ItemStack chosen = choose(raw, stored);
            if (kind == Kind.MACHINE && chosen.stackSize == 0) {
                chosen.stackSize = 1;
                catalysts.add(chosen);
                continue;
            }
            if (kind != Kind.MACHINE) {
                chosen.stackSize = 1;
                int slot = width > 0 ? (i / width) * 3 + i % width : i;
                if (slot >= 9) throw new Failure("invalid_pattern");
                grid[slot] = chosen;
            } else in.add(AEItemStack.create(chosen));
        }
        if (kind == Kind.MACHINE) {
            GTRecipe recipe = (GTRecipe) nativeRecipe;
            for (FluidStack fluid : recipe.mFluidInputs)
                if (fluid != null && fluid.amount > 0) in.add(AEFluidStack.create(fluid));
            // A probabilistic by-product must never become an AE completion condition.
            boolean guaranteedGoal = false;
            for (int i = 0; i < recipe.mOutputs.length; i++) {
                ItemStack item = recipe.mOutputs[i];
                if (item == null || item.stackSize <= 0 || recipe.getOutputChance(i) < 10000) continue;
                if (same(item, goal)) {
                    out.add(0, AEItemStack.create(item));
                    guaranteedGoal = true;
                } else out.add(AEItemStack.create(item));
            }
            for (int i = 0; i < recipe.mFluidOutputs.length; i++) {
                FluidStack fluid = recipe.mFluidOutputs[i];
                if (fluid == null || fluid.amount <= 0 || recipe.getFluidOutputChance(i) < 10000) continue;
                if (fluidGoal != null && fluidGoal.isFluidEqual(fluid)) {
                    out.add(0, AEFluidStack.create(fluid));
                    guaranteedGoal = true;
                } else out.add(AEFluidStack.create(fluid));
            }
            if (!guaranteedGoal) throw new Failure("random_recipe_output");
            if (in.isEmpty() || out.isEmpty()) throw new Failure("invalid_pattern");
            inputs = in.toArray(new IAEStack<?>[0]);
        } else {
            inputs = new IAEStack<?>[9];
            for (int i = 0; i < 9; i++) inputs[i] = AEItemStack.create(grid[i]);
            out.add(AEItemStack.create(goal));
        }
        outputs = out.toArray(new IAEStack<?>[0]);
        if (draftInputs != null) {
            inputs = PatternAmounts.scale(draftInputs, 1, 1);
            outputs = PatternAmounts.scale(draftOutputs, 1, 1);
            if (java.util.Arrays.stream(inputs)
                .noneMatch(java.util.Objects::nonNull)
                || java.util.Arrays.stream(outputs)
                    .noneMatch(this::isCompletionOutput))
                throw new Failure("recipe_output_changed");
        }
        if (kind == Kind.MACHINE && multiplier != 1) {
            IAEStack<?>[] scaledInputs = PatternAmounts.scale(inputs, multiplier, 1);
            IAEStack<?>[] scaledOutputs = PatternAmounts.scale(outputs, multiplier, 1);
            inputs = scaledInputs;
            outputs = scaledOutputs;
        }
    }

    private static ItemStack choose(Object raw, List<IAEItemStack> stored) {
        List<?> choices = raw instanceof List ? (List<?>) raw : java.util.Collections.singletonList(raw);
        ItemStack first = null, best = null;
        long bestCount = -1;
        for (Object value : choices) if (value instanceof ItemStack expected) {
            if (first == null) first = expected;
            for (IAEItemStack stock : stored) {
                ItemStack actual = stock.getItemStack();
                if (actual.getItem() == expected.getItem() && stock.getStackSize() > bestCount
                    && GTUtility.areUnificationsEqual(actual, expected, false)) {
                    bestCount = stock.getStackSize();
                    best = actual.copy();
                    best.stackSize = expected.stackSize;
                }
            }
        }
        if (first == null) throw new Failure("unsupported_auto_recipe");
        ItemStack chosen = best == null ? first.copy() : best;
        if (chosen.getItemDamage() == 32767) chosen.setItemDamage(0);
        return chosen;
    }

    public static boolean same(ItemStack a, ItemStack b) {
        return a != null && b != null
            && a.getItem() == b.getItem()
            && a.getItemDamage() == b.getItemDamage()
            && ItemStack.areItemStackTagsEqual(a, b);
    }

    /** Check the selected native output after AE encoding, preserving the distinction between items and fluids. */
    public boolean isGoal(IAEStack<?> output) {
        return output instanceof IAEItemStack item && same(item.getItemStack(), goal)
            || output instanceof IAEFluidStack fluid && fluidGoal != null
                && fluidGoal.isFluidEqual(fluid.getFluidStack());
    }

    /** Edited processing drafts may finish on any retained guaranteed native output, including fluids. */
    public boolean isCompletionOutput(IAEStack<?> output) {
        if (draftOutputs == null) return isGoal(output);
        GTRecipe recipe = (GTRecipe) nativeRecipe;
        if (output instanceof IAEItemStack item) {
            for (int i = 0; i < recipe.mOutputs.length; i++) {
                ItemStack expected = recipe.mOutputs[i];
                if (expected != null && expected.stackSize > 0
                    && recipe.getOutputChance(i) >= 10000
                    && same(item.getItemStack(), expected)) return true;
            }
        } else if (output instanceof IAEFluidStack fluid) {
            for (int i = 0; i < recipe.mFluidOutputs.length; i++) {
                FluidStack expected = recipe.mFluidOutputs[i];
                if (expected != null && expected.amount > 0
                    && recipe.getFluidOutputChance(i) >= 10000
                    && expected.isFluidEqual(fluid.getFluidStack())) return true;
            }
        }
        return false;
    }

    public static final class Failure extends RuntimeException {

        public final String code;

        public Failure(String code) {
            super(code);
            this.code = code;
        }
    }
}
