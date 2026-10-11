package dev.gtnh.portprobe;

import net.minecraftforge.common.config.Configuration;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

@Mod(
    modid = "singleporthttpprobe",
    name = "Single Port HTTP Probe",
    version = ProbeSettings.VERSION,
    acceptedMinecraftVersions = "[1.7.10]",
    acceptableRemoteVersions = "*")
public final class ProbeMod {

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        Configuration config = new Configuration(event.getSuggestedConfigurationFile());
        config.load();
        ProbeSettings.enabled = config.getBoolean(
            "enabled",
            "general",
            true,
            "Serve read-only HTTP on the existing Minecraft TCP port. Restart required.");
        ProbeSettings.logRequests = config.getBoolean(
            "logRequests",
            "general",
            true,
            "Log HTTP detection and requests, at most once per second per log type.");
        if (config.hasChanged()) config.save();
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        ProbeSettings.LOG.info(
            "Single Port HTTP Probe {}: enabled={}. Open http://<game-host>:<game-port>/ ; HTTP only.",
            ProbeSettings.VERSION,
            ProbeSettings.enabled);
    }
}
