package dev.gtnh.factoryautomation.mixin;

import net.minecraft.world.chunk.Chunk;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.gtnh.factoryautomation.monitor.MonitorHooks;

@Mixin(Chunk.class)
public abstract class MixinMonitorChunk {

    @Inject(method = { "func_150812_a", "removeTileEntity" }, at = @At("RETURN"))
    private void factoryautomation$changed(CallbackInfo callback) {
        MonitorHooks.changed((Chunk) (Object) this);
    }

    @Inject(method = "removeInvalidTileEntity", at = @At("RETURN"), remap = false)
    private void factoryautomation$invalid(CallbackInfo callback) {
        MonitorHooks.changed((Chunk) (Object) this);
    }
}
