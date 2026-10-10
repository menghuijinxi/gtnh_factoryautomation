package dev.gtnh.factoryautomation.mixin;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.client.gui.AEBaseGui;
import appeng.container.AEBaseContainer;
import dev.gtnh.factoryautomation.ae.wireless.WirelessDevice;
import dev.gtnh.factoryautomation.client.WirelessNetworkButton;
import dev.gtnh.factoryautomation.gui.WirelessAEGui;

@Mixin(value = AEBaseGui.class, remap = false)
public abstract class MixinWirelessAEGui extends GuiContainer {

    protected MixinWirelessAEGui(Container container) {
        super(container);
    }

    @Inject(method = "initGui", at = @At("RETURN"), remap = true)
    private void factoryautomation$networkButton(CallbackInfo callback) {
        if (inventorySlots instanceof AEBaseContainer container
            && WirelessAEGui.tile(container) instanceof WirelessDevice) {
            buttonList.add(new WirelessNetworkButton(guiLeft + xSize, guiTop + 30, inventorySlots.windowId));
        }
    }
}
