package dev.gtnh.aechinesenumbers;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;

@Mod(
    modid = "aechinesenumbers",
    name = "Chinese Numbers",
    version = "0.2.1",
    acceptedMinecraftVersions = "[1.7.10]",
    acceptableRemoteVersions = "*",
    dependencies = "after:appliedenergistics2;after:ae2fc;after:modularui2;after:modularui;after:gtnhlib")
public final class AeChineseNumbers {

    @SidedProxy(
        clientSide = "dev.gtnh.aechinesenumbers.client.ClientProxy",
        serverSide = "dev.gtnh.aechinesenumbers.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void initialize(FMLInitializationEvent event) {
        proxy.initialize();
    }
}
