package dev.gtnh.portprobe.catalog;

import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebRecipes;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;

/** Reads registered machine recipes. Item names and images are supplied through the common presentation service. */
public final class GregTechRecipes {

    private GregTechRecipes() {}

    public static void register() {
        WebRecipes.register(
            () -> RecipeMap.ALL_RECIPE_MAPS.values()
                .stream()
                .flatMap(
                    map -> map.getAllRecipes()
                        .stream()
                        .flatMap(recipe -> entries(map, recipe)))
                .iterator());
    }

    /** Index every native output type, including recipes with no item outputs at all. */
    static java.util.stream.Stream<WebRecipes.Entry> entries(RecipeMap<?> map, GTRecipe recipe) {
        return java.util.stream.Stream.concat(
            java.util.Arrays.stream(recipe.mOutputs)
                .filter(java.util.Objects::nonNull)
                .map(output -> new MachineEntry(map, recipe, output, null)),
            java.util.Arrays.stream(recipe.mFluidOutputs)
                .filter(output -> output != null && output.getFluid() != null && output.amount > 0)
                .map(output -> new MachineEntry(map, recipe, null, output)));
    }

    private static final class MachineEntry implements WebRecipes.Entry {

        private final RecipeMap<?> map;
        private final GTRecipe recipe;
        private final ItemStack item;
        private final FluidStack fluid;

        private MachineEntry(RecipeMap<?> map, GTRecipe recipe, ItemStack item, FluidStack fluid) {
            this.map = map;
            this.recipe = recipe;
            this.item = item;
            this.fluid = fluid;
        }

        @Override
        public Object nativeRecipe() {
            return recipe;
        }

        @Override
        public String recipeMap() {
            return map.unlocalizedName;
        }

        @Override
        public ItemStack output() {
            return item;
        }

        @Override
        public FluidStack fluidOutput() {
            return fluid;
        }

        @Override
        public Object[] itemInputs() {
            return recipe.mInputs;
        }

        @Override
        public FluidStack[] fluidInputs() {
            return recipe.mFluidInputs;
        }

        @Override
        public String machine() {
            return StatCollector.translateToLocal(category());
        }

        private String category() {
            return recipe.getRecipeCategory() == null ? map.unlocalizedName
                : recipe.getRecipeCategory().unlocalizedName;
        }

        @Override
        public JsonObject machinePresentation() {
            return WebCatalog.recipeCategory(category(), machine());
        }

        @Override
        public JsonObject describe() {
            JsonObject row = new JsonObject();
            row.addProperty("machine", machine());
            row.addProperty("kind", "machine");
            row.addProperty("durationTicks", recipe.mDuration);
            row.addProperty("eut", Integer.toString(recipe.mEUt));
            row.addProperty("special", recipe.mSpecialValue);
            row.add("inputs", WebRecipes.ingredients(recipe.mInputs));
            JsonArray out = new JsonArray();
            for (int i = 0; i < recipe.mOutputs.length; i++) if (recipe.mOutputs[i] != null) {
                JsonObject item = WebCatalog.describe(recipe.mOutputs[i], recipe.mOutputs[i].stackSize);
                item.addProperty("chance", recipe.getOutputChance(i));
                out.add(item);
            }
            row.add("outputs", out);
            row.add("fluidInputs", fluids(recipe.mFluidInputs, null));
            row.add("fluidOutputs", fluids(recipe.mFluidOutputs, recipe));
            return row;
        }
    }

    private static JsonArray fluids(FluidStack[] stacks, GTRecipe recipe) {
        JsonArray out = new JsonArray();
        for (int i = 0; i < stacks.length; i++) {
            FluidStack stack = stacks[i];
            if (stack == null || stack.getFluid() == null || stack.amount <= 0) continue;
            JsonObject row = WebCatalog.describe(stack, stack.amount);
            row.addProperty("amount", Integer.toString(stack.amount));
            if (recipe != null) row.addProperty("chance", recipe.getFluidOutputChance(i));
            row.addProperty(
                "color",
                stack.getFluid()
                    .getColor(stack) & 0xffffff);
            out.add(row);
        }
        return out;
    }
}
