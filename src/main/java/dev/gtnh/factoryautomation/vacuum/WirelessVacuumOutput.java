package dev.gtnh.factoryautomation.vacuum;

import java.util.Collection;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;

import dev.gtnh.factoryautomation.gui.WirelessHatchGui;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.common.tileentities.machines.multi.nanochip.MTENanochipAssemblyComplex;
import gregtech.common.tileentities.machines.multi.nanochip.factory.VacuumFactoryElement;
import gregtech.common.tileentities.machines.multi.nanochip.hatches.MTEHatchVacuumConveyorOutput;

public final class WirelessVacuumOutput extends MTEHatchVacuumConveyorOutput implements WirelessVacuumEndpoint {

    private final WirelessVacuumBinding binding = new WirelessVacuumBinding(this);

    @Override
    public WirelessVacuumBinding vacuumBinding() {
        return binding;
    }

    @Override
    protected boolean forceUseMui2() {
        return true;
    }

    @Override
    public ModularPanel buildUI(PosGuiData data, PanelSyncManager sync, UISettings settings) {
        return WirelessHatchGui
            .attach(super.buildUI(data, sync, settings), sync, this, "factoryautomation.vacuum.select_channel");
    }

    @Override
    public void saveNBTData(NBTTagCompound tag) {
        super.saveNBTData(tag);
        binding.save(tag);
    }

    @Override
    public void loadNBTData(NBTTagCompound tag) {
        super.loadNBTData(tag);
        binding.load(tag);
    }

    @Override
    public void setItemNBT(NBTTagCompound tag) {
        super.setItemNBT(tag);
        tag.removeTag(WirelessVacuumBinding.TAG);
    }

    public WirelessVacuumOutput(int id, String name, String displayName) {
        super(id, name, displayName, 9);
    }

    private WirelessVacuumOutput(String name, int tier, String[] description, ITexture[][][] textures) {
        super(name, tier, description, textures);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity base) {
        return new WirelessVacuumOutput(mName, mTier, mDescriptionArray, mTextures);
    }

    @Override
    public String[] getDescription() {
        return WirelessVacuumContent.description(false);
    }

    @Override
    public MTENanochipAssemblyComplex wirelessController() {
        return mainController;
    }

    @Override
    public void setMainController(MTENanochipAssemblyComplex controller) {
        super.setMainController(controller);
        WirelessVacuumLinks.update(this);
    }

    @Override
    public void onFirstTick(IGregTechTileEntity base) {
        WirelessVacuumLinks.load(this);
        super.onFirstTick(base);
    }

    @Override
    public void onColorChangeServer(byte color) {
        WirelessVacuumLinks.update(this);
        super.onColorChangeServer(color);
    }

    @Override
    public void getNeighbours(Collection<VacuumFactoryElement> neighbours) {
        WirelessVacuumLinks.neighbours(this, neighbours);
    }

    @Override
    public boolean canConnectOnSide(ForgeDirection side) {
        return false;
    }

    @Override
    public void onPostTick(IGregTechTileEntity base, long tick) {
        if (base.isServerSide() && tick % 20 == VACUUM_MOVE_TICK) WirelessVacuumLinks.update(this);
        super.onPostTick(base, tick);
    }

    @Override
    public void onUnload() {
        WirelessVacuumLinks.unload(this);
        super.onUnload();
    }

    @Override
    public void onRemoval() {
        WirelessVacuumLinks.unload(this);
        super.onRemoval();
    }
}
