package dev.gtnh.factoryautomation.assembly;

import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;

/** Separate network binding allows the source AE network and the dispatch network to differ. */
public final class AssemblyDispatchPort extends dev.gtnh.factoryautomation.ae.wireless.WirelessInputBus {

    public AssemblyDispatchPort(int id, String name, String displayName) {
        super(id, true, name, displayName);
    }

    public AssemblyDispatchPort(String name, int tier, String[] description, ITexture[][][] textures) {
        super(name, true, tier, description, textures);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity base) {
        return new AssemblyDispatchPort(mName, mTier, mDescriptionArray, mTextures);
    }

    @Override
    protected void refreshItemList() {}

    @Override
    protected void updateAllInformationSlots() {}

    @Override
    public void updateInformationSlot(int index) {}

    @Override
    public void startRecipeProcessing() {}

    @Override
    public gregtech.api.recipe.check.CheckRecipeResult endRecipeProcessing(
        gregtech.api.metatileentity.implementations.MTEMultiBlockBase controller) {
        return gregtech.api.recipe.check.CheckRecipeResultRegistry.SUCCESSFUL;
    }

    @Override
    public net.minecraft.item.ItemStack getFirstValidStack(boolean match) {
        return null;
    }

    @Override
    public com.cleanroommc.modularui.screen.ModularPanel buildUI(com.cleanroommc.modularui.factory.PosGuiData data,
        com.cleanroommc.modularui.value.sync.PanelSyncManager sync,
        com.cleanroommc.modularui.screen.UISettings settings) {
        return AssemblyEndpointGui.build(this, data, sync, settings, "factoryautomation.assembly.port_hint");
    }

    @Override
    public String[] getDescription() {
        return new String[] {
            "§b" + net.minecraft.util.StatCollector
                .translateToLocal("gt.blockmachines.factoryautomation.assembly_dispatch_port.name"),
            "§7" + net.minecraft.util.StatCollector.translateToLocal("factoryautomation.assembly.port_hint") };
    }
}
