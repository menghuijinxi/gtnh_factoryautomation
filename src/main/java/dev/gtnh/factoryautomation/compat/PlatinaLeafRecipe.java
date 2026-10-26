package dev.gtnh.factoryautomation.compat;

import java.util.Collection;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import bartworks.system.material.WerkstoffLoader;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;
import dev.gtnh.factoryautomation.FactoryAutomation;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;

/** Optional recipe integration using only GT's existing registry API, without linking TST or CropsNH classes. */
public final class PlatinaLeafRecipe {

    public static final String MAP = "tst.common.recipe.IntensifyChemicalDistorterRecipeMap.name";
    public static final int LEAVES = 252;

    private PlatinaLeafRecipe() {}

    /** TST 0.8.0-RC1.4 registers its recipes in loadComplete, so our optional after dependency is required here. */
    public static void register() {
        if (!Loader.isModLoaded("TwistSpaceTechnology") || !Loader.isModLoaded("cropsnh")) return;
        RecipeMap<?> map = RecipeMap.ALL_RECIPE_MAPS.get(MAP);
        Item item = GameRegistry.findItem("cropsnh", "materialLeaf");
        // Verified against CropsNH 2.0.129's MaterialLeafLoader; also check the variant identity before registering.
        ItemStack leaf = item == null ? null : new ItemStack(item, LEAVES, 12);
        if (map == null || leaf == null || !"item.cropsnh:materialLeaf.platinaLeaf".equals(leaf.getUnlocalizedName())) {
            FactoryAutomation.LOG.warn("Skipped platina leaf recipe: optional recipe map or leaf variant unavailable");
            return;
        }
        // Do not duplicate an existing leaf recipe, including one supplied by a pack script or another addon.
        for (GTRecipe recipe : map.getAllRecipes()) {
            for (ItemStack input : recipe.mInputs) {
                if (input != null && input.stackSize > 0 && input.isItemEqual(leaf)) return;
            }
        }
        ItemStack powder = WerkstoffLoader.PTMetallicPowder.get(OrePrefixes.dust, 28);
        GTRecipe source = findSource(map.getAllRecipes(), powder);
        if (source == null) {
            FactoryAutomation.LOG.warn("Skipped platina leaf recipe: expected unique TST platinum recipe unavailable");
            return;
        }
        GTRecipe added = map.addRecipe(withLeaves(source, powder, leaf));
        if (added == null) FactoryAutomation.LOG.warn("Skipped platina leaf recipe: recipe collision");
        else FactoryAutomation.LOG.info("Added TST deep chemical distortion recipe using {} platina leaves", LEAVES);
    }

    static GTRecipe findSource(Collection<GTRecipe> recipes, ItemStack powder) {
        GTRecipe source = null;
        for (GTRecipe recipe : recipes) {
            if (!recipe.mEnabled || recipe.mFakeRecipe
                || recipe.mInputs.length != 2
                || recipe.mFluidInputs.length != 2
                || recipe.mDuration != 400
                || recipe.mEUt != 1920
                || recipe.mSpecialValue != 9900
                // GTRecipe.copy() drops metadata; the verified TST recipe has none. Skip changed recipes safely.
                || !recipe.getMetadataStorage()
                    .getEntries()
                    .isEmpty())
                continue;
            int consumed = 0;
            boolean hasPowder = false;
            for (ItemStack input : recipe.mInputs) {
                if (input == null) continue;
                if (input.stackSize > 0) consumed++;
                if (input.stackSize == 28 && input.isItemEqual(powder)) hasPowder = true;
            }
            if (consumed != 1 || !hasPowder
                || !hasFluid(recipe, "chlorine", 3760)
                || !hasFluid(recipe, "oxygen", 45000)) continue;
            if (source != null) return null;
            source = recipe;
        }
        return source;
    }

    private static boolean hasFluid(GTRecipe recipe, String name, int amount) {
        for (FluidStack fluid : recipe.mFluidInputs) {
            if (fluid != null && fluid.amount == amount
                && name.equals(
                    fluid.getFluid()
                        .getName()))
                return true;
        }
        return false;
    }

    static GTRecipe withLeaves(GTRecipe source, ItemStack powder, ItemStack leaf) {
        GTRecipe copy = source.copy();
        copy.setRecipeCategory(source.getRecipeCategory());
        copy.setNeiDesc(source.getNeiDesc());
        for (int index = 0; index < copy.mInputs.length; index++) {
            ItemStack input = copy.mInputs[index];
            if (input != null && input.stackSize > 0 && input.isItemEqual(powder)) {
                copy.mInputs[index] = leaf.copy();
                copy.mInputs[index].stackSize = LEAVES;
            }
        }
        return copy;
    }
}
