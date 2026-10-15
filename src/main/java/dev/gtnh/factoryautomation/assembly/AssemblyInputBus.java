package dev.gtnh.factoryautomation.assembly;

import net.minecraft.item.ItemStack;

import dev.gtnh.factoryautomation.ae.wireless.WirelessInputBus;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;

/** A wireless request endpoint. Native ME extraction and generic inventory access are deliberately empty. */
public final class AssemblyInputBus extends WirelessInputBus {

    public AssemblyInputBus(int id, String name, String displayName) {
        super(id, true, name, displayName);
    }

    public AssemblyInputBus(String name, int tier, String[] description, ITexture[][][] textures) {
        super(name, true, tier, description, textures);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity base) {
        return new AssemblyInputBus(mName, mTier, mDescriptionArray, mTextures);
    }

    @Override
    public void startRecipeProcessing() {}

    @Override
    public boolean needsPeriodicChecks() {
        return true;
    }

    @Override
    public CheckRecipeResult endRecipeProcessing(MTEMultiBlockBase controller) {
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    @Override
    protected void refreshItemList() {}

    @Override
    protected void updateAllInformationSlots() {}

    @Override
    public void updateInformationSlot(int index) {}

    @Override
    public ItemStack getFirstValidStack(boolean match) {
        return null;
    }

    @Override
    public ItemStack getFirstStack() {
        return null;
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return null;
    }

    @Override
    public void updateSlots() {}

    @Override
    public com.cleanroommc.modularui.screen.ModularPanel buildUI(com.cleanroommc.modularui.factory.PosGuiData data,
        com.cleanroommc.modularui.value.sync.PanelSyncManager sync,
        com.cleanroommc.modularui.screen.UISettings settings) {
        return AssemblyEndpointGui.build(this, data, sync, settings, "factoryautomation.assembly.input_hint");
    }

    @Override
    public String[] getDescription() {
        return new String[] {
            "§b" + net.minecraft.util.StatCollector
                .translateToLocal("gt.blockmachines.factoryautomation.assembly_input_bus.name"),
            "§7" + net.minecraft.util.StatCollector.translateToLocal("factoryautomation.assembly.input_hint") };
    }
}
