package dev.gtnh.factoryautomation.ae;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;

/** Shared recipe snapshot, built after recipe registration on the first ore classification in a server session. */
final class SifterOreMaterials {

    private static final String PREFIX = "crushedPurified";
    private static Set<String> materials;

    private SifterOreMaterials() {}

    static boolean contains(String material) {
        if (materials == null) {
            Set<String> names = new HashSet<>();
            for (GTRecipe recipe : RecipeMaps.sifterRecipes.getAllRecipes()) {
                if (!recipe.mEnabled || recipe.mFakeRecipe || recipe.mInputs == null) continue;
                for (ItemStack input : recipe.mInputs) {
                    if (input == null) continue;
                    for (int id : OreDictionary.getOreIDs(input)) names.add(OreDictionary.getOreName(id));
                }
            }
            materials = fromOreNames(names);
        }
        return materials.contains(material);
    }

    static Set<String> fromOreNames(Iterable<String> names) {
        Set<String> result = new HashSet<>();
        for (String name : names) {
            if (name.startsWith(PREFIX) && name.length() > PREFIX.length()) result.add(name.substring(PREFIX.length()));
        }
        return result;
    }

    static void clear() {
        materials = null;
    }
}
