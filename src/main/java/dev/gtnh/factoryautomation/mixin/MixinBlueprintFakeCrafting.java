package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import appeng.me.cluster.implementations.CraftingCPUCluster;
import dev.gtnh.factoryautomation.blueprint.BlueprintBatchPattern;

@Mixin(value = CraftingCPUCluster.class, remap = false)
public abstract class MixinBlueprintFakeCrafting {

    @Redirect(
        method = "executeCrafting",
        require = 2,
        at = @At(
            value = "INVOKE",
            target = "Lappeng/me/cluster/implementations/CraftingCPUCluster$finalOutput;isFakeCrafting()Z"))
    private boolean factoryautomation$prepareOnly(CraftingCPUCluster.finalOutput output) {
        return output.isFakeCrafting() || BlueprintBatchPattern.isReceipt(output.getOriginalOutput());
    }
}
