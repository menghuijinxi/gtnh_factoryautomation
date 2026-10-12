package dev.gtnh.factoryautomation.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingMedium;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.me.cache.CraftingGridCache;
import dev.gtnh.factoryautomation.blueprint.BlueprintBatchPattern;

@Mixin(value = CraftingGridCache.class, remap = false)
public abstract class MixinBlueprintCraftingMedium {

    @Shadow
    @Final
    protected IGrid grid;

    @Inject(method = "getMediums", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$materialMedium(ICraftingPatternDetails pattern,
        CallbackInfoReturnable<List<ICraftingMedium>> callback) {
        if (pattern instanceof BlueprintBatchPattern batch) callback.setReturnValue(batch.mediums(grid));
    }
}
