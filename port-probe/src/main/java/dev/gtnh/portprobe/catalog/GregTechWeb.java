package dev.gtnh.portprobe.catalog;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebRecipes;
import dev.gtnh.portprobe.api.web.WebResources;
import gregtech.api.items.MetaGeneratedItem;
import gregtech.api.items.MetaGeneratedItemX32;
import gregtech.api.recipe.RecipeMap;

/** Optional GT adapter belongs to the shared server mod, not the AE block. */
public final class GregTechWeb {

    private GregTechWeb() {}

    public static void register() {
        WebCatalog.registerIcons(stack -> {
            if (!(stack.getItem() instanceof MetaGeneratedItem)) return null;
            MetaGeneratedItem item = (MetaGeneratedItem) stack.getItem();
            if (item instanceof MetaGeneratedItemX32) {
                MetaGeneratedItemX32 material = (MetaGeneratedItemX32) item;
                Object icon;
                short[] rgb;
                try {
                    icon = ((Object) material).getClass()
                        .getMethod("getIconContainer", int.class)
                        .invoke(material, stack.getItemDamage());
                    rgb = (short[]) ((Object) material).getClass()
                        .getMethod("getRGBa", ItemStack.class)
                        .invoke(material, stack);
                } catch (ReflectiveOperationException unsupported) {
                    return null;
                }
                if (icon != null) {
                    return new WebResources.Sprite(
                        path(WebCatalog.field(icon, "iconResource")),
                        path(WebCatalog.field(icon, "iconFallbackResource")),
                        path(WebCatalog.field(icon, "iconOverlayResource")),
                        ((rgb[0] & 255) << 16) | ((rgb[1] & 255) << 8) | (rgb[2] & 255),
                        false);
                }
            }
            if (stack.getItemDamage() < item.mOffset) return null;
            return new WebResources.Sprite(
                "assets/gregtech/textures/items/" + item.getUnlocalizedName()
                    .replace("item.", "") + "/" + (stack.getItemDamage() - item.mOffset) + ".png",
                null,
                null,
                0xffffff,
                false);
        });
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
                                        public ItemStack output() {
                                            return output;
                                        }

                                        @Override
                                        public String machine() {
                                            return WebResources.translate(map.unlocalizedName, map.unlocalizedName);
                                        }

                                        @Override
                                        public JsonObject describe() {
                                            JsonObject row = new JsonObject();
                                            row.addProperty(
                                                "machine",
                                                WebResources.translate(map.unlocalizedName, map.unlocalizedName));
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

    private static String path(Object value) {
        if (!(value instanceof ResourceLocation)) return null;
        ResourceLocation resource = (ResourceLocation) value;
        return "assets/" + resource.getResourceDomain() + "/" + resource.getResourcePath();
    }

    private static JsonArray fluids(FluidStack[] stacks) {
        JsonArray out = new JsonArray();
        for (FluidStack stack : stacks) if (stack != null && stack.getFluid() != null) {
            JsonObject row = new JsonObject();
            row.addProperty("name", stack.getLocalizedName());
            row.addProperty(
                "registry",
                stack.getFluid()
                    .getName());
            row.addProperty("amount", Integer.toString(stack.amount));
            out.add(row);
        }
        return out;
    }
}
