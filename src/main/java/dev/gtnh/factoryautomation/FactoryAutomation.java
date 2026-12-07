package dev.gtnh.factoryautomation;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.registry.GameRegistry;
import dev.gtnh.factoryautomation.ae.CategoryNetworkIndex;
import dev.gtnh.factoryautomation.ae.wireless.WirelessContent;
import dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime;
import dev.gtnh.factoryautomation.command.UpgradeCommand;
import dev.gtnh.factoryautomation.gui.UpgradeGuiHandler;
import dev.gtnh.factoryautomation.item.CategoryFilterCardItem;
import dev.gtnh.factoryautomation.item.FactoryCommandItem;
import dev.gtnh.factoryautomation.item.ToolBagItem;
import dev.gtnh.factoryautomation.network.PreviewNetwork;
import dev.gtnh.factoryautomation.network.ToolBagNetwork;
import dev.gtnh.factoryautomation.network.WirelessNetwork;
import dev.gtnh.factoryautomation.proxy.CommonProxy;
import dev.gtnh.factoryautomation.toolbag.ToolBagMaterials;
import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;
import dev.gtnh.factoryautomation.upgrade.GregTechUpgradeDetector;
import dev.gtnh.factoryautomation.upgrade.UpgradeService;

@Mod(
    modid = FactoryAutomation.MOD_ID,
    name = "Factory Automation",
    version = Tags.VERSION,
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:gregtech@[5.09.54.183,5.09.54.264];required-after:structurelib@[1.4.45,1.4.47];required-after:appliedenergistics2@[rv3-beta-1073-GTNH,rv3-beta-1095-GTNH];required-after:ae2fc@[1.5.110-gtnh,1.5.116-gtnh];after:cropsnh;after:TwistSpaceTechnology;after:serverutilities;after:singleporthttpprobe")
public final class FactoryAutomation {

    public static final String MOD_ID = "factoryautomation";
    public static final Logger LOG = LogManager.getLogger(MOD_ID);

    @Mod.Instance(MOD_ID)
    public static FactoryAutomation instance;

    @SidedProxy(
        clientSide = "dev.gtnh.factoryautomation.proxy.ClientProxy",
        serverSide = "dev.gtnh.factoryautomation.proxy.CommonProxy")
    public static CommonProxy proxy;

    public static FactoryCommandItem commandItem;
    public static CategoryFilterCardItem categoryCard;
    public static ToolBagItem toolBag;
    public static dev.gtnh.factoryautomation.item.StorageDiagnosticItem storageDiagnostic;
    public static dev.gtnh.factoryautomation.item.MachineBlueprintItem blueprintTool;
    public static dev.gtnh.factoryautomation.machineweb.MachineWebItem machineWebCover;
    public static dev.gtnh.factoryautomation.monitor.MonitorItem machineMonitor;
    public static dev.gtnh.factoryautomation.monitor.MonitorBlock machineMonitorBlock;
    private UpgradeService upgrades;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        dev.gtnh.factoryautomation.monitor.MonitorNetwork.init();
        PreviewNetwork.init();
        dev.gtnh.factoryautomation.network.WebAccountNetwork.init();
        dev.gtnh.factoryautomation.network.WebPresentationNetwork.init();
        WirelessNetwork.init();
        dev.gtnh.factoryautomation.network.StorageDiagnosticNetwork.init();
        ToolBagNetwork.init();
        dev.gtnh.factoryautomation.network.BlueprintNetwork.init();
        WirelessContent.preInit(event.getModConfigurationDirectory());
        dev.gtnh.factoryautomation.vacuum.WirelessVacuumContent.preInit(event.getModConfigurationDirectory());
        dev.gtnh.factoryautomation.assembly.AssemblyContent.preInit(event.getModConfigurationDirectory());
        dev.gtnh.factoryautomation.ae.web.WebContent.preInit();
        dev.gtnh.factoryautomation.ae.terminal.TerminalContent.preInit();
        commandItem = new FactoryCommandItem();
        GameRegistry.registerItem(commandItem, "command");
        categoryCard = new CategoryFilterCardItem();
        GameRegistry.registerItem(categoryCard, "category_card");
        toolBag = new ToolBagItem();
        GameRegistry.registerItem(toolBag, "tool_bag");
        blueprintTool = new dev.gtnh.factoryautomation.item.MachineBlueprintItem();
        GameRegistry.registerItem(blueprintTool, "machine_blueprint");
        storageDiagnostic = new dev.gtnh.factoryautomation.item.StorageDiagnosticItem();
        GameRegistry.registerItem(storageDiagnostic, "storage_diagnostic");
        machineWebCover = new dev.gtnh.factoryautomation.machineweb.MachineWebItem();
        GameRegistry.registerItem(machineWebCover, "machine_web_cover");
        machineMonitor = new dev.gtnh.factoryautomation.monitor.MonitorItem();
        GameRegistry.registerItem(machineMonitor, "machine_monitor");
        machineMonitorBlock = new dev.gtnh.factoryautomation.monitor.MonitorBlock();
        GameRegistry.registerBlock(machineMonitorBlock, "machine_monitor_block");
        GameRegistry.registerTileEntity(
            dev.gtnh.factoryautomation.monitor.TileMonitor.class,
            "factoryautomation:machine_monitor_block");
        NetworkRegistry.INSTANCE.registerGuiHandler(this, new UpgradeGuiHandler());
    }

    public UpgradeService getUpgrades() {
        return upgrades;
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        dev.gtnh.factoryautomation.monitor.MonitorRuntime.init();
        GameRegistry.addShapelessRecipe(new ItemStack(machineMonitorBlock), machineMonitor);
        GameRegistry.addShapelessRecipe(new ItemStack(machineMonitor), machineMonitorBlock);
        GameRegistry.addShapelessRecipe(
            new ItemStack(machineMonitor),
            Items.comparator,
            Items.ender_pearl,
            Items.redstone,
            Items.iron_ingot);
        WirelessContent.init();
        dev.gtnh.factoryautomation.vacuum.WirelessVacuumContent.init();
        dev.gtnh.factoryautomation.assembly.AssemblyContent.init();
        dev.gtnh.factoryautomation.ae.web.WebContent.init();
        dev.gtnh.factoryautomation.ae.terminal.TerminalContent.init();
        gregtech.api.covers.CoverRegistry.registerCover(
            new ItemStack(machineWebCover),
            gregtech.api.render.TextureFactory.of(machineWebCover),
            dev.gtnh.factoryautomation.machineweb.MachineWebCover::new,
            gregtech.api.covers.CoverPlacer.builder()
                .onlyPlaceIf(
                    (side, stack, tile) -> tile instanceof gregtech.api.interfaces.tileentity.IGregTechTileEntity
                        && tile instanceof gregtech.api.interfaces.tileentity.IMachineProgress)
                .build());
        GameRegistry
            .addShapelessRecipe(new ItemStack(machineWebCover), Items.iron_ingot, Items.comparator, Items.redstone);
        if (cpw.mods.fml.common.FMLCommonHandler.instance()
            .getSide()
            .isServer()) dev.gtnh.factoryautomation.ae.web.WebContent.call("init", null, null);
        ToolBagMaterials.register();
        cpw.mods.fml.common.event.FMLInterModComms
            .sendMessage("Waila", "register", "dev.gtnh.factoryautomation.ae.wireless.WirelessWaila.register");
        WirelessRuntime wireless = new WirelessRuntime();
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(wireless);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(wireless);
        ToolBagRuntime toolBags = new ToolBagRuntime();
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(toolBags);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(toolBags);
        // Accessible starter recipe; the eventual GT progression recipe is still being designed.
        GameRegistry.addShapelessRecipe(new ItemStack(commandItem), Items.paper, Items.redstone, Items.stick);
        GameRegistry.addShapelessRecipe(new ItemStack(blueprintTool), Items.paper, Items.ender_pearl, Items.redstone);
        for (ItemStack networkTool : appeng.api.AEApi.instance()
            .definitions()
            .items()
            .networkTool()
            .maybeStack(1)
            .asSet()) GameRegistry.addShapelessRecipe(new ItemStack(storageDiagnostic), networkTool, Items.comparator);
        GameRegistry.addShapedRecipe(
            new ItemStack(toolBag),
            "LLL",
            "ICI",
            "LLL",
            'L',
            Items.leather,
            'I',
            Items.iron_ingot,
            'C',
            net.minecraft.init.Blocks.chest);
        for (ItemStack blankCard : appeng.api.AEApi.instance()
            .definitions()
            .materials()
            .advCard()
            .maybeStack(1)
            .asSet()) {
            GameRegistry.addShapelessRecipe(new ItemStack(categoryCard), blankCard, Items.comparator);
        }
        proxy.init();
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        WirelessContent.postInit();
        dev.gtnh.factoryautomation.assembly.AssemblyContent.postInit();
    }

    @Mod.EventHandler
    public void loadComplete(FMLLoadCompleteEvent event) {
        dev.gtnh.factoryautomation.compat.PlatinaLeafRecipe.register();
        dev.gtnh.factoryautomation.compat.NaquadahFuelRecipes.register();
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        dev.gtnh.factoryautomation.monitor.MonitorRuntime.start();
        dev.gtnh.factoryautomation.ae.diagnostic.TransferObservations.clear();
        dev.gtnh.factoryautomation.ae.web.WebContent.call("start", null, null);
        dev.gtnh.factoryautomation.network.WebAccountNetwork.clear();
        dev.gtnh.factoryautomation.network.WebPresentationNetwork.clear();
        dev.gtnh.factoryautomation.network.BlueprintNetwork.clear();
        CategoryNetworkIndex.clearNetworks();
        WirelessRuntime.clear();
        dev.gtnh.factoryautomation.vacuum.WirelessVacuumLinks.clear();
        dev.gtnh.factoryautomation.assembly.AssemblyRuntime.clear();
        WirelessNetwork.clear();
        PreviewNetwork.clearServer();
        ToolBagNetwork.clear();
        ToolBagRuntime.clear();
        // Server startup follows every mod's init/postInit and rebuilds the snapshot for each server session.
        GregTechUpgradeDetector detector = GregTechUpgradeDetector.create();
        upgrades = new UpgradeService(detector);
        event.registerServerCommand(new UpgradeCommand(detector));
        LOG.info(
            "Upgrade detector: {} variants, {} families, {} registered glass alternatives",
            detector.variantCount(),
            detector.familyCount(),
            detector.alternativeGlassCount());
    }

    @Mod.EventHandler
    public void serverStopped(FMLServerStoppedEvent event) {
        dev.gtnh.factoryautomation.monitor.MonitorRuntime.stop();
        dev.gtnh.factoryautomation.ae.diagnostic.TransferObservations.clear();
        dev.gtnh.factoryautomation.ae.web.WebContent.call("stop", null, null);
        dev.gtnh.factoryautomation.network.WebAccountNetwork.clear();
        dev.gtnh.factoryautomation.network.WebPresentationNetwork.clear();
        dev.gtnh.factoryautomation.network.BlueprintNetwork.clear();
        CategoryNetworkIndex.clearNetworks();
        WirelessRuntime.clear();
        dev.gtnh.factoryautomation.vacuum.WirelessVacuumLinks.clear();
        dev.gtnh.factoryautomation.assembly.AssemblyRuntime.clear();
        WirelessNetwork.clear();
        upgrades = null;
        PreviewNetwork.clearServer();
        ToolBagNetwork.clear();
        ToolBagRuntime.clear();
    }
}
