package dev.gtnh.factoryautomation.ae.pattern;

import static gregtech.api.util.GTRecipeConstants.COMPRESSION_TIER;

import goodgenerator.api.recipe.GoodGeneratorRecipeMaps;
import goodgenerator.blocks.tileEntity.MTEPreciseAssembler;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.RecipeMapWorkable;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.common.tileentities.machines.multi.compressor.MTEHIPCompressor;

/**
 * Read-only destination rules for GT 5.09.54.183. Never calls ProcessingLogic, checkProcessing or mode setters.
 * Additional machine-specific constraints belong here, independently of AE inventories and web requests.
 */
final class MachineRecipeChecks {

    private MachineRecipeChecks() {}

    static boolean supports(IMetaTileEntity machine, RecipeMap<?> map) {
        return machine instanceof RecipeMapWorkable workable && map != null
            && (workable.getRecipeMap() == map || workable.getAvailableRecipeMaps()
                .contains(map));
    }

    static long voltage(IMetaTileEntity machine) {
        if (machine instanceof MTEPreciseAssembler precise) return precise.getMachineVoltageLimit();
        if (machine instanceof MTEBasicMachine basic) return basic.maxEUInput();
        return machine instanceof MTEMultiBlockBase multi ? multi.getMaxInputVoltage() : 0;
    }

    static PatternTargetFailure check(IMetaTileEntity machine, PatternRecipe recipe) {
        if (machine instanceof MTEMultiBlockBase multi && !multi.mMachine) return PatternTargetFailure.UNFORMED;
        if (!(machine instanceof RecipeMapWorkable workable)) return PatternTargetFailure.UNSUPPORTED;
        // Available maps describe all modes. Only the current mode is a valid automatic destination.
        if (workable.getRecipeMap() != recipe.map) return PatternTargetFailure.MODE;
        GTRecipe nativeRecipe = (GTRecipe) recipe.nativeRecipe;
        int compression = nativeRecipe.getMetadataOrDefault(COMPRESSION_TIER, 0);
        // The shared compressor map does not make HIP a destination for ordinary compression patterns.
        if (compression == 0 && machine instanceof MTEHIPCompressor) return PatternTargetFailure.COMPRESSOR_REQUIRED;
        // Basic GT machines reject advanced compression. Only the audited HIP rule is enabled for tier 1.
        if (compression != 0 && !(machine instanceof MTEHIPCompressor && compression == 1)) {
            if (compression == 1) return PatternTargetFailure.HIP_REQUIRED;
            if (compression == 2) return PatternTargetFailure.BLACK_HOLE_REQUIRED;
            return PatternTargetFailure.UNSUPPORTED;
        }
        if (machine instanceof MTEPreciseAssembler precise
            && recipe.map == GoodGeneratorRecipeMaps.preciseAssemblerRecipes
            && nativeRecipe.mSpecialValue > precise.getCasingTier() + 1) return PatternTargetFailure.TIER;
        if (voltage(machine) < Math.max(0, nativeRecipe.mEUt)) return PatternTargetFailure.POWER;
        // HIP normally consumes and voids tier-1 inputs if it starts them while overheated. Do not select it then.
        if (machine instanceof MTEHIPCompressor hip && compression == 1 && (hip.getUpdateData() & 1) != 0)
            return PatternTargetFailure.OVERHEATED;
        return null;
    }
}
