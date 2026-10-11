package dev.gtnh.factoryautomation.mixin;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;

@Mixin(Container.class)
public abstract class MixinToolBagContainer {

    @Inject(method = "slotClick", at = @At("HEAD"))
    private void factoryautomation$repackToolBag(int slot, int button, int mode, EntityPlayer player,
        CallbackInfoReturnable<ItemStack> callback) {
        ToolBagRuntime.beforeSlotClick((Container) (Object) this, slot, button, mode, player);
    }
}
