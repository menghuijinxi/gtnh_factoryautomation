package dev.gtnh.factoryautomation.ae.wireless;

/** Marks only our wireless variants; ordinary GT hatches keep their original cable behavior. */
public interface WirelessHatch {

    WirelessBinding wirelessBinding();
}
