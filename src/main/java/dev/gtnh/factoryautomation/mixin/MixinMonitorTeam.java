package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.gtnh.factoryautomation.monitor.MonitorRuntime;
import serverutils.lib.data.ForgePlayer;
import serverutils.lib.data.ForgeTeam;

/** Leave events fire before the old team is cleared; settle ownership only after the operation returns. */
@Mixin(value = ForgeTeam.class, remap = false)
public abstract class MixinMonitorTeam {

    @WrapMethod(method = "addMember")
    private boolean factoryautomation$join(ForgePlayer player, boolean simulate, Operation<Boolean> original) {
        try {
            return original.call(player, simulate);
        } finally {
            if (!simulate) MonitorRuntime.membershipSettled(player.getId());
        }
    }

    @WrapMethod(method = { "removeMember", "forceAddMember" })
    private boolean factoryautomation$change(ForgePlayer player, Operation<Boolean> original) {
        try {
            return original.call(player);
        } finally {
            MonitorRuntime.membershipSettled(player.getId());
        }
    }
}
