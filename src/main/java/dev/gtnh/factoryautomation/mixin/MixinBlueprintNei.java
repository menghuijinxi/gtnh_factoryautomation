package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.gtnh.factoryautomation.blueprint.BlueprintNei;

@Pseudo
@Mixin(targets = "blockrenderer6343.integration.nei.GuiMultiblockHandler", remap = false)
public abstract class MixinBlueprintNei {

    @Inject(method = "initGui()V", at = @At("RETURN"))
    private void factoryautomation$blueprint(CallbackInfo callback) {
        BlueprintNei.addButton(this);
    }
}
