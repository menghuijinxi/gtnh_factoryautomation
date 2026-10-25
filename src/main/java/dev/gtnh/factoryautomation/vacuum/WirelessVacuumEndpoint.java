package dev.gtnh.factoryautomation.vacuum;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.common.tileentities.machines.multi.nanochip.MTENanochipAssemblyComplex;
import gregtech.common.tileentities.machines.multi.nanochip.factory.VacuumFactoryElement;

public interface WirelessVacuumEndpoint extends VacuumFactoryElement {

    IGregTechTileEntity getBaseMetaTileEntity();

    MTENanochipAssemblyComplex wirelessController();

    WirelessVacuumBinding vacuumBinding();
}
