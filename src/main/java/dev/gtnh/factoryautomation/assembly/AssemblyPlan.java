package dev.gtnh.factoryautomation.assembly;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;
import gregtech.api.util.GTUtility;

/** Plans a complete concrete recipe before touching a cache, including duplicate ingredients and fluid NBT. */
public final class AssemblyPlan {

    public final ItemStack[] stages;
    public final FluidStack[] fluids;
    private final int[] itemDebits, fluidDebits;

    private AssemblyPlan(ItemStack[] stages, FluidStack[] fluids, int[] items, int[] liquids) {
        this.stages = stages;
        this.fluids = fluids;
        this.itemDebits = items;
        this.fluidDebits = liquids;
    }

    public static AssemblyPlan create(RecipeAssemblyLine recipe, ItemStack[] stock, FluidStack[] liquid, int parallel) {
        if (parallel < 1 || recipe.mInputs.length == 0 || recipe.mInputs.length > 16) return null;
        int[] debits = new int[stock.length], fluidDebits = new int[liquid.length];
        ItemStack[] stages = new ItemStack[recipe.mInputs.length];
        for (int stage = 0; stage < stages.length; stage++) {
            for (int i = 0; i < stock.length; i++) {
                ItemStack candidate = stock[i];
                if (candidate == null) continue;
                int each = RecipeAssemblyLine.getMatchedIngredientAmount(
                    candidate,
                    recipe.mInputs[stage],
                    recipe.mOreDictAlt == null ? null : recipe.mOreDictAlt[stage]);
                long amount = (long) each * parallel;
                if (each <= 0 || amount > Integer.MAX_VALUE) continue;
                // A stage must expose one concrete item. It may draw from several equal stacks in the cache.
                long available = 0;
                for (int j = 0; j < stock.length; j++)
                    if (stock[j] != null && GTUtility.areStacksEqual(candidate, stock[j]))
                        available += stock[j].stackSize - debits[j];
                if (available < amount) continue;
                int left = (int) amount;
                for (int j = 0; j < stock.length && left > 0; j++) {
                    if (stock[j] == null || !GTUtility.areStacksEqual(candidate, stock[j])) continue;
                    int take = Math.min(left, stock[j].stackSize - debits[j]);
                    debits[j] += take;
                    left -= take;
                }
                stages[stage] = candidate.copy();
                stages[stage].stackSize = (int) amount;
                break;
            }
            if (stages[stage] == null) return null;
        }
        FluidStack[] fluids = new FluidStack[recipe.mFluidInputs.length];
        for (int f = 0; f < fluids.length; f++) {
            long needed = (long) recipe.mFluidInputs[f].amount * parallel;
            if (needed <= 0 || needed > Integer.MAX_VALUE) return null;
            int left = (int) needed;
            for (int i = 0; i < liquid.length && left > 0; i++) {
                if (liquid[i] == null || !liquid[i].isFluidEqual(recipe.mFluidInputs[f])) continue;
                int take = Math.min(left, liquid[i].amount - fluidDebits[i]);
                fluidDebits[i] += take;
                left -= take;
            }
            if (left > 0) return null;
            fluids[f] = recipe.mFluidInputs[f].copy();
            fluids[f].amount = (int) needed;
        }
        return new AssemblyPlan(stages, fluids, debits, fluidDebits);
    }

    public static int maximum(RecipeAssemblyLine recipe, ItemStack[] items, FluidStack[] fluids, int limit) {
        int low = 0, high = Math.max(0, limit);
        if (recipe.mOutput.stackSize > 0) high = Math.min(high, Integer.MAX_VALUE / recipe.mOutput.stackSize);
        while (low < high) {
            int middle = low + (int) (((long) high - low + 1) / 2);
            if (create(recipe, items, fluids, middle) != null) low = middle;
            else high = middle - 1;
        }
        return low;
    }

    public static boolean matches(RecipeAssemblyLine recipe, ICraftingPatternDetails details) {
        if (details == null || details.isCraftable()) return false;
        IAEItemStack[] outputs = details.getCondensedOutputs();
        if (outputs.length != 1 || outputs[0] == null
            || !GTUtility.areStacksEqual(outputs[0].getItemStack(), recipe.mOutput)
            || recipe.mOutput.stackSize <= 0
            || outputs[0].getStackSize() % recipe.mOutput.stackSize != 0) return false;
        long multiplier = outputs[0].getStackSize() / recipe.mOutput.stackSize;
        if (multiplier < 1 || multiplier > Integer.MAX_VALUE) return false;
        AssemblyStacks declared = new AssemblyStacks();
        for (IAEStack<?> stack : details.getAEInputs()) {
            if (stack == null) continue;
            if (stack.getStackSize() <= 0 || stack.getStackSize() > Integer.MAX_VALUE) return false;
            if (stack instanceof IAEItemStack item) declared.add(item.getItemStack());
            else if (stack instanceof IAEFluidStack fluid) declared.add(fluid.getFluidStack());
            else return false;
        }
        ItemStack[] items = declared.items.toArray(new ItemStack[0]);
        FluidStack[] fluids = declared.fluids.toArray(new FluidStack[0]);
        AssemblyPlan plan = create(recipe, items, fluids, (int) multiplier);
        if (plan == null) return false;
        plan.withdraw(items, fluids);
        return declared.empty();
    }

    /** Called immediately after planning on the server thread; performs no network extraction. */
    public void withdraw(ItemStack[] stock, FluidStack[] liquid) {
        for (int i = 0; i < itemDebits.length; i++) if (itemDebits[i] > 0) stock[i].stackSize -= itemDebits[i];
        for (int i = 0; i < fluidDebits.length; i++) if (fluidDebits[i] > 0) liquid[i].amount -= fluidDebits[i];
    }
}
