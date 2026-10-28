package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import ggfab.mte.MTEAdvAssLine;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;

@Mixin(value = MTEAdvAssLine.class, remap = false)
public interface AccessorAssemblyLine {

    @Accessor("currentRecipe")
    RecipeAssemblyLine factoryautomation$currentRecipe();

    @Accessor("currentRecipeParallel")
    int factoryautomation$currentParallel();

    @Accessor("stuck")
    boolean factoryautomation$stuck();
}
