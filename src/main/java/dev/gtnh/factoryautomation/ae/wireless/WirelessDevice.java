package dev.gtnh.factoryautomation.ae.wireless;

/** Marks our standalone AE variants; their original inventory and tick logic remains in AE. */
public interface WirelessDevice {

    WirelessAEState wirelessState();
}
