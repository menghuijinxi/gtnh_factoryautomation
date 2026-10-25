package dev.gtnh.factoryautomation.gui;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.tileentity.TileEntity;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.InteractionSyncHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ButtonWidget;

import dev.gtnh.factoryautomation.network.WirelessNetwork;
import gregtech.api.metatileentity.MetaTileEntity;

/** All wireless hatch variants expose the same selector without changing their GT inventory controls. */
public final class WirelessHatchGui {

    private WirelessHatchGui() {}

    public static ModularPanel attach(ModularPanel panel, PanelSyncManager syncManager, MetaTileEntity hatch) {
        return attach(panel, syncManager, hatch, "factoryautomation.wireless.select_network");
    }

    public static ModularPanel attach(ModularPanel panel, PanelSyncManager syncManager, MetaTileEntity hatch,
        String label) {
        InteractionSyncHandler open = new InteractionSyncHandler().setOnMousePressed(mouse -> {
            if (mouse.mouseButton != 0 || syncManager.isClient()
                || !(syncManager.getPlayer() instanceof EntityPlayerMP)) return;
            TileEntity tile = (TileEntity) hatch.getBaseMetaTileEntity();
            WirelessNetwork.openSelector((EntityPlayerMP) syncManager.getPlayer(), tile);
        });
        return panel.child(
            new ButtonWidget<>().size(64, 20)
                .leftRel(1)
                .top(30)
                .background(GuiTextures.MC_BUTTON)
                .hoverBackground(GuiTextures.MC_BUTTON_HOVERED)
                .overlay(
                    IKey.lang(label)
                        .color(0xE0E0E0)
                        .shadow(true))
                .hoverOverlay(
                    IKey.lang(label)
                        .color(0xFFFFA0)
                        .shadow(true))
                // Side controls lie outside the main panel; NEI must reserve their actual widget bounds.
                .excludeAreaInRecipeViewer()
                .syncHandler(open));
    }
}
