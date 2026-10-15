package dev.gtnh.factoryautomation.ae.wireless;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;

import appeng.api.util.AECableType;
import dev.gtnh.factoryautomation.gui.WirelessHatchGui;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.common.tileentities.machines.MTEHatchInputME;

public class WirelessInputHatch extends MTEHatchInputME implements WirelessHatch {

    private final WirelessBinding binding = new WirelessBinding(new WirelessGtEndpoint(this));

    public WirelessInputHatch(int id, boolean advanced, String name, String displayName) {
        super(id, advanced, name, displayName);
    }

    protected WirelessInputHatch(String name, boolean advanced, int tier, String[] description,
        ITexture[][][] textures) {
        super(name, advanced, tier, description, textures);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity base) {
        return new WirelessInputHatch(mName, autoPullAvailable, mTier, mDescriptionArray, mTextures);
    }

    @Override
    public WirelessBinding wirelessBinding() {
        return binding;
    }

    @Override
    protected boolean forceUseMui2() {
        return true;
    }

    @Override
    public ModularPanel buildUI(PosGuiData data, PanelSyncManager syncManager, UISettings settings) {
        return WirelessHatchGui.attach(super.buildUI(data, syncManager, settings), syncManager, this);
    }

    @Override
    public void onFirstTick(IGregTechTileEntity base) {
        super.onFirstTick(base);
        if (base.isServerSide()) WirelessRuntime.register(binding);
    }

    @Override
    public AECableType getCableConnectionType(ForgeDirection direction) {
        return AECableType.NONE;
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
        tag.removeTag("factoryWireless");
    }
}
