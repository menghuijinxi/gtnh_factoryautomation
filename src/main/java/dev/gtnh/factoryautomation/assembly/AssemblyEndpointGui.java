package dev.gtnh.factoryautomation.assembly;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;

import dev.gtnh.factoryautomation.gui.WirelessHatchGui;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.modularui2.GTGuis;

final class AssemblyEndpointGui {

    private AssemblyEndpointGui() {}

    static ModularPanel build(MetaTileEntity hatch, PosGuiData data, PanelSyncManager sync, UISettings settings,
        String hint) {
        ModularPanel panel = GTGuis.mteTemplatePanelBuilder(hatch, data, sync, settings)
            .setHeight(110)
            .doesBindPlayerInventory(false)
            .doesAddGhostCircuitSlot(false)
            .doesAddGregTechLogo(false)
            .build();
        panel.child(
            IKey.lang(hint)
                .asWidget()
                .pos(8, 20)
                .size(160, 72));
        return WirelessHatchGui.attach(panel, sync, hatch);
    }
}
