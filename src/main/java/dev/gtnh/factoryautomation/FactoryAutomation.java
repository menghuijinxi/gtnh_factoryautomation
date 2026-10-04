package dev.gtnh.factoryautomation;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import dev.gtnh.factoryautomation.command.UpgradeCommand;
import dev.gtnh.factoryautomation.upgrade.GregTechUpgradeDetector;

@Mod(
    modid = FactoryAutomation.MOD_ID,
    name = "Factory Automation",
    version = Tags.VERSION,
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:gregtech@[5.09.54.183]")
public final class FactoryAutomation {

    public static final String MOD_ID = "factoryautomation";
    public static final Logger LOG = LogManager.getLogger(MOD_ID);

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        // Server startup follows every mod's init/postInit and rebuilds the snapshot for each server session.
        GregTechUpgradeDetector detector = GregTechUpgradeDetector.create();
        event.registerServerCommand(new UpgradeCommand(detector));
        LOG.info(
            "Upgrade detector: {} variants, {} families, {} registered glass alternatives",
            detector.variantCount(),
            detector.familyCount(),
            detector.alternativeGlassCount());
    }
}
