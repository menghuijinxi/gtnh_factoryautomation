package dev.gtnh.factoryautomation.mixin;

import net.minecraft.server.integrated.IntegratedServer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.gtnh.factoryautomation.monitor.MonitorHooks;

@Mixin(IntegratedServer.class)
public abstract class MixinMonitorPause {

    @Shadow
    private boolean isGamePaused;

    @Inject(method = "tick", at = @At("HEAD"))
    private void factoryautomation$paused(CallbackInfo callback) {
        if (isGamePaused) MonitorHooks.paused();
    }
}
