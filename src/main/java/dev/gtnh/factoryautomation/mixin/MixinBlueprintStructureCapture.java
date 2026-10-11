package dev.gtnh.factoryautomation.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.gtnh.factoryautomation.blueprint.BlueprintCapture;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.structure.error.StructureError;

@Mixin(value = MTEEnhancedMultiBlockBase.class, remap = false)
public abstract class MixinBlueprintStructureCapture {

    @Inject(method = "checkPiece(Ljava/lang/String;III)Z", at = @At("HEAD"))
    private void factoryautomation$beginLegacy(String piece, int horizontal, int vertical, int depth,
        CallbackInfoReturnable<Boolean> callback) {
        BlueprintCapture.begin((MTEEnhancedMultiBlockBase<?>) (Object) this, piece, horizontal, vertical, depth, null);
    }

    @Inject(method = "checkPiece(Ljava/lang/String;III)Z", at = @At("RETURN"))
    private void factoryautomation$finishLegacy(String piece, int horizontal, int vertical, int depth,
        CallbackInfoReturnable<Boolean> callback) {
        BlueprintCapture.finish((MTEEnhancedMultiBlockBase<?>) (Object) this, callback.getReturnValue());
    }

    @Inject(method = "checkPiece(Ljava/lang/String;IIILjava/util/List;)Z", at = @At("HEAD"))
    private void factoryautomation$begin(String piece, int horizontal, int vertical, int depth,
        List<StructureError> errors, CallbackInfoReturnable<Boolean> callback) {
        BlueprintCapture
            .begin((MTEEnhancedMultiBlockBase<?>) (Object) this, piece, horizontal, vertical, depth, errors);
    }

    @Inject(method = "checkPiece(Ljava/lang/String;IIILjava/util/List;)Z", at = @At("RETURN"))
    private void factoryautomation$finish(String piece, int horizontal, int vertical, int depth,
        List<StructureError> errors, CallbackInfoReturnable<Boolean> callback) {
        BlueprintCapture.finish((MTEEnhancedMultiBlockBase<?>) (Object) this, callback.getReturnValue());
    }
}
