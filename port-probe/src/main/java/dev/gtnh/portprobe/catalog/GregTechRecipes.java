package dev.gtnh.portprobe.catalog;

import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebRecipes;
import gregtech.api.recipe.RecipeMap;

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
                        .flatMap(
                            recipe -> java.util.Arrays.stream(recipe.mOutputs)
                                .filter(java.util.Objects::nonNull).<WebRecipes
                                    .Entry>map(output -> new WebRecipes.Entry() {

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
                                            return output;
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
                                            for (int i = 0; i < recipe.mOutputs.length; i++)
                                                if (recipe.mOutputs[i] != null) {
                                                    JsonObject item = WebCatalog
                                                        .describe(recipe.mOutputs[i], recipe.mOutputs[i].stackSize);
                                                    item.addProperty("chance", recipe.getOutputChance(i));
                                                    out.add(item);
                                                }
                                            row.add("outputs", out);
                                            row.add("fluidInputs", fluids(recipe.mFluidInputs));
                                            row.add("fluidOutputs", fluids(recipe.mFluidOutputs));
                                            return row;
                                        }
                                    })))
                .iterator());
    }

    private static JsonArray fluids(FluidStack[] stacks) {
        JsonArray out = new JsonArray();
        for (FluidStack stack : stacks) if (stack != null && stack.getFluid() != null) {
            JsonObject row = WebCatalog.describe(stack, stack.amount);
            row.addProperty("amount", Integer.toString(stack.amount));
            row.addProperty(
                "color",
                stack.getFluid()
                    .getColor(stack) & 0xffffff);
            out.add(row);
        }
        return out;
    }
}
