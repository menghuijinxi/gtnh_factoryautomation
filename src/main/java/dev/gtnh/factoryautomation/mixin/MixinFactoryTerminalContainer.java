package dev.gtnh.factoryautomation.mixin;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.container.AEBaseContainer;
import appeng.container.sync.SyncRegistrar;
import appeng.util.Platform;
import dev.gtnh.factoryautomation.ae.terminal.TerminalAccess;
import dev.gtnh.factoryautomation.ae.terminal.TerminalContainer;
import dev.gtnh.factoryautomation.ae.terminal.TerminalSession;

@Mixin(value = AEBaseContainer.class, remap = false)
public abstract class MixinFactoryTerminalContainer implements TerminalContainer {

    @Shadow
    protected abstract SyncRegistrar syncRegistrar();

    @Unique
    private TerminalSession factoryautomation$session;

    @Inject(method = "<init>(Lnet/minecraft/entity/player/InventoryPlayer;Ljava/lang/Object;)V", at = @At("RETURN"))
    private void factoryautomation$init(InventoryPlayer inventory, Object anchor, CallbackInfo callback) {
        if (TerminalAccess.supports(anchor))
            factoryautomation$session = new TerminalSession((AEBaseContainer) (Object) this, syncRegistrar());
    }

    @Override
    public TerminalSession factoryautomation$terminal() {
        return factoryautomation$session;
    }

    @Inject(method = "detectAndSendChanges", at = @At("HEAD"), remap = true)
    private void factoryautomation$tick(CallbackInfo callback) {
        if (factoryautomation$session != null && Platform.isServer()) factoryautomation$session.tick();
    }

    @Inject(method = "canInteractWith", at = @At("HEAD"), cancellable = true, remap = true)
    private void factoryautomation$access(EntityPlayer player, CallbackInfoReturnable<Boolean> callback) {
        if (factoryautomation$session != null && Platform.isServer()
            && !TerminalAccess.valid((AEBaseContainer) (Object) this, player)) callback.setReturnValue(false);
    }
}
