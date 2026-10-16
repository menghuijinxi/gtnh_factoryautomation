package dev.gtnh.portprobe.catalog;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebRecipes;

/** Optional Thaumcraft registry, without loading Thaumcraft or its client classes on other packs. */
public final class ArcaneRecipes {

    private ArcaneRecipes() {}

    public static void register() {
        WebRecipes.register(() -> {
            List<WebRecipes.Entry> entries = new ArrayList<>();
            try {
                for (Object recipe : (List<?>) Class.forName("thaumcraft.api.ThaumcraftApi")
                    .getMethod("getCraftingRecipes")
                    .invoke(null)) {
                    String name = recipe.getClass()
                        .getName();
                    if (!name.equals("thaumcraft.api.crafting.ShapedArcaneRecipe")
                        && !name.equals("thaumcraft.api.crafting.ShapelessArcaneRecipe")) continue;
                    Object value = recipe.getClass()
                        .getMethod("getInput")
                        .invoke(recipe);
                    final Object[] input = value instanceof List ? ((List<?>) value).toArray() : (Object[]) value;
                    final int width = name.endsWith(".ShapedArcaneRecipe") ? recipe.getClass()
                        .getField("width")
                        .getInt(recipe) : 0;
                    final ItemStack output = (ItemStack) recipe.getClass()
                        .getMethod("getRecipeOutput")
                        .invoke(recipe);
                    if (output == null) continue;
                    entries.add(new WebRecipes.Entry() {

                        @Override
                        public ItemStack output() {
                            return output;
                        }

                        @Override
                        public Object nativeRecipe() {
                            return recipe;
                        }

                        @Override
                        public Object[] itemInputs() {
                            return input;
                        }

                        @Override
                        public JsonObject describe() {
                            JsonObject row = new JsonObject();
                            row.addProperty("machine", "神秘时代奥术工作台");
                            row.addProperty("kind", "arcane");
                            row.addProperty("width", width);
                            row.add("inputs", WebRecipes.ingredients(input));
                            JsonArray out = new JsonArray();
                            out.add(WebCatalog.describe(output, output.stackSize));
                            row.add("outputs", out);
                            return row;
                        }
                    });
                }
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                dev.gtnh.portprobe.ProbeSettings.LOG.warn("Unable to index native arcane recipes", unavailable);
            }
            return entries.iterator();
        });
    }
}
