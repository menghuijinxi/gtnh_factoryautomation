package dev.gtnh.factoryautomation.assembly;

import net.minecraftforge.fluids.FluidStack;

import dev.gtnh.factoryautomation.ae.wireless.WirelessInputHatch;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;

public final class AssemblyInputHatch extends WirelessInputHatch {

    public AssemblyInputHatch(int id, String name, String displayName) {
        super(id, true, name, displayName);
    }

    public AssemblyInputHatch(String name, int tier, String[] description, ITexture[][][] textures) {
        super(name, true, tier, description, textures);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity base) {
        return new AssemblyInputHatch(mName, mTier, mDescriptionArray, mTextures);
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
    public void onPostTick(IGregTechTileEntity base, long tick) {
        if (base.isServerSide() && tick % 20 == 0) base.setActive(AssemblyRuntime.online(this));
    }

    @Override
    protected void updateAllInformationSlots() {}

    @Override
    public FluidStack getFirstValidStack(boolean match) {
        return null;
    }

    @Override
    public FluidStack[] getStoredFluids() {
        return new FluidStack[0];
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
                .translateToLocal("gt.blockmachines.factoryautomation.assembly_input_hatch.name"),
            "§7" + net.minecraft.util.StatCollector.translateToLocal("factoryautomation.assembly.input_hint") };
    }
}
