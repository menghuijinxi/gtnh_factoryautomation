package dev.gtnh.factoryautomation.mixin;

import net.minecraft.entity.player.EntityPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.storage.data.IAEStackType;
import appeng.api.util.IConfigManager;
import appeng.items.contents.PinsHandler;
import appeng.parts.reporting.AbstractPartTerminal;
import dev.gtnh.factoryautomation.ae.terminal.PartFactoryTerminal;
import dev.gtnh.factoryautomation.ae.terminal.TerminalAccess;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;

/** Factory pages use the mounted terminal's inventory browsing settings and player filters. */
@Mixin(value = AbstractPartTerminal.class, remap = false)
public abstract class MixinFactoryTerminalStorage {

    @Unique
    private PartFactoryTerminal factoryautomation$owner() {
        PartFactoryTerminal part = TerminalAccess.part(this);
        return part == (Object) this ? null : part;
    }

    @Inject(method = "getConfigManager", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$config(CallbackInfoReturnable<IConfigManager> callback) {
        PartFactoryTerminal part = factoryautomation$owner();
        if (part != null) callback.setReturnValue(part.getConfigManager());
    }

    @Inject(method = "getTypeFilter", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$filter(EntityPlayer player,
        CallbackInfoReturnable<Reference2BooleanMap<IAEStackType<?>>> callback) {
        PartFactoryTerminal part = factoryautomation$owner();
        if (part != null) callback.setReturnValue(part.getTypeFilter(player));
    }

    @Inject(method = "getPinsHandler", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$pins(EntityPlayer player, CallbackInfoReturnable<PinsHandler> callback) {
        PartFactoryTerminal part = factoryautomation$owner();
        if (part != null) callback.setReturnValue(part.getPinsHandler(player));
    }

    @Inject(method = "getSearchString", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$search(EntityPlayer player, CallbackInfoReturnable<String> callback) {
        PartFactoryTerminal part = factoryautomation$owner();
        if (part != null) callback.setReturnValue(part.getSearchString(player));
    }

    @Inject(method = "saveSearchString", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$search(String search, EntityPlayer player, CallbackInfo callback) {
        PartFactoryTerminal part = factoryautomation$owner();
        if (part != null) {
            part.saveSearchString(search, player);
            callback.cancel();
        }
    }
}
