package dev.gtnh.factoryautomation.mixin;

import java.util.EnumSet;

import net.minecraftforge.common.util.ForgeDirection;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import appeng.me.helpers.AENetworkProxy;
import appeng.me.helpers.IGridProxyable;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessEnergyReceiver;
import dev.gtnh.factoryautomation.ae.wireless.WirelessDevice;
import dev.gtnh.factoryautomation.ae.wireless.WirelessHatch;

@Mixin(value = AENetworkProxy.class, remap = false)
public abstract class MixinWirelessProxy {

    @Shadow
    @Final
    private IGridProxyable gp;

    @ModifyVariable(method = "setValidSides", at = @At("HEAD"), argsOnly = true, remap = false)
    private EnumSet<ForgeDirection> factoryautomation$wirelessSides(EnumSet<ForgeDirection> sides) {
        return gp instanceof WirelessHatch
            || gp instanceof WirelessDevice && !(gp instanceof TileWirelessEnergyReceiver)
                ? EnumSet.noneOf(ForgeDirection.class)
                : sides;
    }
}
