package dev.gtnh.factoryautomation.mixin;

import net.minecraft.entity.player.InventoryPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import appeng.api.storage.ITerminalHost;
import appeng.api.util.IConfigManager;
import appeng.container.implementations.ContainerMEMonitorable;
import dev.gtnh.factoryautomation.ae.terminal.TerminalAccess;
import dev.gtnh.factoryautomation.ae.terminal.TerminalPreferences;

/** Native setting packets must update the viewer's preferences instead of the shared terminal part. */
@Mixin(value = ContainerMEMonitorable.class, remap = false)
public abstract class MixinFactoryTerminalInventoryView {

    @Redirect(
        method = "<init>(Lnet/minecraft/entity/player/InventoryPlayer;Lappeng/api/storage/ITerminalHost;Z)V",
        at = @At(
            value = "INVOKE",
            target = "Lappeng/api/storage/ITerminalHost;getConfigManager()Lappeng/api/util/IConfigManager;"))
    private IConfigManager factoryautomation$playerView(ITerminalHost host, InventoryPlayer inventory,
        ITerminalHost monitorable, boolean bindInventory) {
        return TerminalAccess.supports(host) ? TerminalPreferences.inventoryView(inventory.player)
            : host.getConfigManager();
    }
}
