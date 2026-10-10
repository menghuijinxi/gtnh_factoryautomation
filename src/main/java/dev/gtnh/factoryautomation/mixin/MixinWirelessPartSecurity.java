package dev.gtnh.factoryautomation.mixin;

import net.minecraft.tileentity.TileEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.parts.AEBasePart;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessBus;

/** A security rejection dismantles the wireless host once, not an ordinary wired part hidden inside it. */
@Mixin(value = AEBasePart.class, remap = false)
public abstract class MixinWirelessPartSecurity {

    @Inject(method = "securityBreak", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$breakWirelessHost(CallbackInfo callback) {
        TileEntity tile = ((AEBasePart) (Object) this).getTile();
        if (tile instanceof TileWirelessBus bus) {
            bus.securityBreak();
            callback.cancel();
        }
    }
}
