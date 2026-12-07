package dev.gtnh.factoryautomation.compat;

import bartworks.system.material.WerkstoffLoader;

import cpw.mods.fml.common.Loader;

import dev.gtnh.factoryautomation.FactoryAutomation;

import goodgenerator.items.GGMaterial;

import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.util.ArrayList;

/**
 * Combines the native emulsion line, retaining all fluid coproducts and independent sludge rolls.
 */
public final class NaquadahFuelRecipes {
    private NaquadahFuelRecipes() {}

    public static void register() {
        if (!Loader.isModLoaded("TwistSpaceTechnology")) {
            return;
        }
        RecipeMap<?> map =
                RecipeMap.ALL_RECIPE_MAPS.get(
                        "tst.recipe.IntensifyChemicalDistorterRecipeMap.name");
        if (map == null) {
            // TST 0.8.0 used the older localization key as its registry identity.
            map =
                    RecipeMap.ALL_RECIPE_MAPS.get(
                            "tst.common.recipe.IntensifyChemicalDistorterRecipeMap.name");
        }
        if (map == null) {
            FactoryAutomation.LOG.warn(
                    "Skipped Naquadah fuel recipes: TST distortion map unavailable");
            return;
        }
        try {
            GTRecipe neutral =
                    NaquadahFuelRecipes.source(
                            RecipeMaps.multiblockChemicalReactorRecipes,
                            new ItemStack[] {
                                Materials.Quicklime.getDust(8), NaquadahFuelRecipes.circuit(3)
                            },
                            new FluidStack[] {GGMaterial.acidNaquadahEmulsion.getFluidOrGas(1000)},
                            new ItemStack[] {
                                Materials.AntimonyTrioxide.getDustSmall(1),
                                WerkstoffLoader.Fluorspar.get(OrePrefixes.dust, 4)
                            },
                            new FluidStack[] {GGMaterial.naquadahEmulsion.getFluidOrGas(1000)},
                            new int[] {10000, 10000});
            ItemStack sludge = GGMaterial.radioactiveSludge.get(OrePrefixes.dust, 1);
            GTRecipe centrifuge =
                    NaquadahFuelRecipes.source(
                            RecipeMaps.centrifugeRecipes,
                            new ItemStack[] {NaquadahFuelRecipes.circuit(1)},
                            new FluidStack[] {GGMaterial.naquadahEmulsion.getFluidOrGas(1000)},
                            new ItemStack[] {
                                NaquadahFuelRecipes.amount(sludge, 4),
                                NaquadahFuelRecipes.amount(sludge, 2),
                                sludge,
                                sludge,
                                sludge,
                                sludge
                            },
                            new FluidStack[] {GGMaterial.naquadahSolution.getFluidOrGas(500)},
                            new int[] {8000, 7500, 5000, 2000, 500, 100});
            GTRecipe distillation =
                    NaquadahFuelRecipes.source(
                            RecipeMaps.distillationTowerRecipes,
                            new ItemStack[0],
                            new FluidStack[] {GGMaterial.naquadahSolution.getFluidOrGas(20)},
                            new ItemStack[0],
                            new FluidStack[] {
                                GGMaterial.naquadahAsphalt.getFluidOrGas(2),
                                GGMaterial.heavyNaquadahFuel.getFluidOrGas(5),
                                GGMaterial.lightNaquadahFuel.getFluidOrGas(10),
                                Materials.Water.getFluid(10L),
                                GGMaterial.naquadahGas.getFluidOrGas(60)
                            },
                            new int[0]);
            NaquadahFuelRecipes.add(map, false, neutral, centrifuge, distillation);
            NaquadahFuelRecipes.add(map, true, neutral, centrifuge, distillation);
        } catch (IllegalArgumentException failure) {
            FactoryAutomation.LOG.warn(
                    "Skipped Naquadah fuel distortion recipes: {}",
                    new Object[] {failure.getMessage()});
        }
    }

    private static void add(
            RecipeMap<?> map,
            boolean naquadria,
            GTRecipe neutral,
            GTRecipe centrifuge,
            GTRecipe distillation) {
        int index;
        int divisor = naquadria ? 4 : 1;
        ItemStack powder =
                naquadria
                        ? Materials.Naquadria.getDust(32)
                        : Materials.NaquadahEnriched.getDust(16);
        FluidStack acid =
                naquadria
                        ? GGMaterial.fluoroantimonicAcid.getFluidOrGas(4000)
                        : Materials.HydrofluoricAcid.getFluid(3000L);
        ItemStack byproduct =
                naquadria
                        ? GGMaterial.extremelyUnstableNaquadah.get(OrePrefixes.dust, 17)
                        : GGMaterial.radioactiveSludge.get(OrePrefixes.dust, 3);
        GTRecipe blast =
                NaquadahFuelRecipes.source(
                        RecipeMaps.blastFurnaceRecipes,
                        new ItemStack[] {powder, NaquadahFuelRecipes.circuit(16)},
                        new FluidStack[] {acid},
                        new ItemStack[] {byproduct},
                        new FluidStack[] {
                            GGMaterial.acidNaquadahEmulsion.getFluidOrGas(naquadria ? 8000 : 2000)
                        },
                        new int[] {10000});
        ItemStack primary =
                naquadria
                        ? GGMaterial.extremelyUnstableNaquadah.get(OrePrefixes.dustSmall, 17)
                        : byproduct.copy();
        if (primary == null) {
            throw new IllegalArgumentException("Missing small extremely unstable Naquadah dust");
        }
        ItemStack[] inputs =
                new ItemStack[] {
                    NaquadahFuelRecipes.amount(powder, powder.stackSize / divisor),
                    Materials.Quicklime.getDust(16),
                    NaquadahFuelRecipes.circuit(16)
                };
        FluidStack inputAcid = acid.copy();
        inputAcid.amount /= divisor;
        for (GTRecipe existing : map.getAllRecipes()) {
            if (!NaquadahFuelRecipes.items(existing.mInputs, inputs, null, existing, true)
                    || !NaquadahFuelRecipes.fluids(
                            existing.mFluidInputs, new FluidStack[] {inputAcid})) continue;
            return;
        }
        ArrayList<ItemStack> outputs = new ArrayList<ItemStack>();
        ArrayList<Integer> chances = new ArrayList<Integer>();
        outputs.add(primary);
        chances.add(10000);
        for (ItemStack output : neutral.mOutputs) {
            outputs.add(NaquadahFuelRecipes.amount(output, output.stackSize * 2));
            chances.add(10000);
        }
        for (int run = 0; run < 2; ++run) {
            for (index = 0; index < centrifuge.mOutputs.length; ++index) {
                outputs.add(centrifuge.mOutputs[index].copy());
                chances.add(centrifuge.getOutputChance(index));
            }
        }
        FluidStack[] fluidOutputs = new FluidStack[distillation.mFluidOutputs.length];
        for (index = 0; index < fluidOutputs.length; ++index) {
            fluidOutputs[index] = distillation.mFluidOutputs[index].copy();
            fluidOutputs[index].amount *= 50;
        }
        int voltage =
                Math.max(
                        Math.max(blast.mEUt, neutral.mEUt),
                        Math.max(centrifuge.mEUt, distillation.mEUt));
        long blastEnergy = NaquadahFuelRecipes.energy(blast);
        if (blastEnergy % (long) divisor != 0L) {
            throw new IllegalArgumentException("Nonintegral blast furnace energy");
        }
        long totalEnergy =
                blastEnergy / (long) divisor
                        + 2L * NaquadahFuelRecipes.energy(neutral)
                        + 2L * NaquadahFuelRecipes.energy(centrifuge)
                        + 50L * NaquadahFuelRecipes.energy(distillation);
        GTRecipe recipe =
                new GTRecipe(
                        false,
                        inputs,
                        outputs.toArray(new ItemStack[0]),
                        null,
                        null,
                        chances.stream().mapToInt(Integer::intValue).toArray(),
                        null,
                        null,
                        new FluidStack[] {inputAcid},
                        fluidOutputs,
                        Math.toIntExact((totalEnergy + (long) voltage - 1L) / (long) voltage),
                        voltage,
                        Math.max(9900, blast.mSpecialValue));
        if (map.addRecipe(recipe) == null) {
            FactoryAutomation.LOG.warn("Skipped Naquadah fuel recipe: input collision");
        } else {
            FactoryAutomation.LOG.info(
                    "Added {} powder fuel distortion recipe",
                    new Object[] {naquadria ? "Naquadria" : "enriched Naquadah"});
        }
    }

    private static long energy(GTRecipe recipe) {
        if (recipe.mDuration <= 0 || recipe.mEUt <= 0) {
            throw new IllegalArgumentException("Invalid source energy");
        }
        return (long) recipe.mDuration * (long) recipe.mEUt;
    }

    private static GTRecipe source(
            RecipeMap<?> map,
            ItemStack[] inputs,
            FluidStack[] fluidInputs,
            ItemStack[] outputs,
            FluidStack[] fluidOutputs,
            int[] chances) {
        GTRecipe found = null;
        for (GTRecipe recipe : map.getAllRecipes()) {
            int index;
            if (!recipe.mEnabled
                    || recipe.mFakeRecipe
                    || recipe.mSpecialItems != null
                    || !NaquadahFuelRecipes.items(recipe.mInputs, inputs, null, recipe, true)
                    || !NaquadahFuelRecipes.items(recipe.mOutputs, outputs, chances, recipe, false)
                    || !NaquadahFuelRecipes.fluids(recipe.mFluidInputs, fluidInputs)
                    || !NaquadahFuelRecipes.fluids(recipe.mFluidOutputs, fluidOutputs)) continue;
            boolean deterministic = true;
            for (index = 0; index < recipe.mFluidInputs.length; ++index) {
                deterministic &= recipe.getFluidInputChance(index) == 10000;
            }
            for (index = 0; index < recipe.mFluidOutputs.length; ++index) {
                deterministic &= recipe.getFluidOutputChance(index) == 10000;
            }
            if (!deterministic) continue;
            if (found != null) {
                throw new IllegalArgumentException("Ambiguous source in " + map.unlocalizedName);
            }
            found = recipe;
        }
        if (found == null) {
            throw new IllegalArgumentException(
                    "Expected source unavailable in " + map.unlocalizedName);
        }
        return found;
    }

    private static boolean items(
            ItemStack[] actual,
            ItemStack[] expected,
            int[] chances,
            GTRecipe recipe,
            boolean input) {
        if (actual.length != expected.length) {
            return false;
        }
        boolean[] used = new boolean[actual.length];
        for (int index = 0; index < expected.length; ++index) {
            boolean matched = false;
            for (int slot = 0; slot < actual.length; ++slot) {
                int chance;
                if (used[slot]
                        || expected[index] == null
                        || !ItemStack.areItemStacksEqual(
                                (ItemStack) actual[slot], (ItemStack) expected[index])) continue;
                chance = input ? recipe.getInputChance(slot) : recipe.getOutputChance(slot);
                if (input
                        ? actual[slot].stackSize > 0 && chance != 10000
                        : chance != chances[index]) continue;
                matched = true;
                used[slot] = true;
                break;
            }
            if (matched) continue;
            return false;
        }
        return true;
    }

    private static boolean fluids(FluidStack[] actual, FluidStack[] expected) {
        if (actual.length != expected.length) {
            return false;
        }
        boolean[] used = new boolean[actual.length];
        for (FluidStack fluid : expected) {
            boolean matched = false;
            for (int index = 0; index < actual.length; ++index) {
                if (used[index] || fluid == null || !fluid.isFluidStackIdentical(actual[index]))
                    continue;
                matched = true;
                used[index] = true;
                break;
            }
            if (matched) continue;
            return false;
        }
        return true;
    }

    private static ItemStack amount(ItemStack stack, int amount) {
        ItemStack result = stack.copy();
        result.stackSize = amount;
        return result;
    }

    private static ItemStack circuit(int mode) {
        return NaquadahFuelRecipes.amount(GTUtility.getIntegratedCircuit(mode), 0);
    }
}
