package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.client.gui.implementations.GuiUpgradeable;
import appeng.client.gui.widgets.GuiImgButton;
import appeng.container.implementations.ContainerUpgradeable;
import dev.gtnh.factoryautomation.ae.CategoryCards;
import dev.gtnh.factoryautomation.client.CategoryCardGui;

@Mixin(value = GuiUpgradeable.class, remap = false)
public abstract class MixinGuiUpgradeable implements CategoryCardGui {

    @Shadow
    @Final
    protected ContainerUpgradeable cvb;
    @Shadow
    protected GuiImgButton oreFilter;

    @Inject(method = "handleButtonVisibility", at = @At("RETURN"))
    private void factoryautomation$hideRegexButton(CallbackInfo callback) {
        factoryautomation$hideCategoryRegex();
    }

    @Override
    public void factoryautomation$hideCategoryRegex() {
        // Client host upgrade inventories are not necessarily synchronized; the container's slots are.
        for (Object object : cvb.inventorySlots) {
            net.minecraft.inventory.Slot slot = (net.minecraft.inventory.Slot) object;
            if (slot.inventory instanceof appeng.parts.automation.UpgradeInventory
                && CategoryCards.isCard(slot.getStack())) {
                if (oreFilter != null) oreFilter.setVisibility(false);
                return;
            }
        }
    }
}
