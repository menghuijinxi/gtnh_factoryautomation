package dev.gtnh.factoryautomation.mixin;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.parts.IPartHost;
import appeng.api.parts.SelectedPart;
import appeng.parts.PartPlacement;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessBus;

/** AE handles part wrench clicks before the wireless block's own activation handler. */
@Mixin(value = PartPlacement.class, remap = false)
public abstract class MixinWirelessPartPlacement {

    @Inject(method = "wrenchLogic", at = @At("HEAD"), cancellable = true)
    private static void factoryautomation$dismantleWirelessBus(EntityPlayer player, World world, int x, int y, int z,
        IPartHost host, SelectedPart selected, CallbackInfoReturnable<Boolean> callback) {
        if (host instanceof TileWirelessBus bus) {
            callback.setReturnValue(
                world.getTileEntity(x, y, z) == bus && selected != null
                    && selected.part != null
                    && selected.part == bus.part()
                    && bus.dismantle(player, selected.side));
        }
    }
}
