package dev.gtnh.factoryautomation.ae.wireless;

import java.io.File;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.oredict.RecipeSorter;

import appeng.api.AEApi;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;

public final class WirelessContent {

    public static BlockNetworkAccessPoint accessPoint;
    private static final int HATCH_COUNT = 8;
    private static int firstId;

    private WirelessContent() {}

    public static void preInit(File configDirectory) {
        WirelessPlacementBinding.init();
        Configuration config = new Configuration(new File(configDirectory, "factoryautomation-wireless.cfg"));
        config.load();
        firstId = config.getInt(
            "firstMetaTileId",
            "registration",
            31900,
            1,
            32762,
            "Eight consecutive GT IDs. Set once before creating a world; do not change for an existing save.");
        // Reject an overflowing custom range instead of silently moving IDs already saved in a world.
        if (firstId + HATCH_COUNT > GregTechAPI.METATILEENTITIES.length) {
            throw new IllegalStateException("Wireless ME hatches need eight GT IDs starting at " + firstId);
        }
        WirelessPlacementBinding.configure(config);
        config.save();
        accessPoint = new BlockNetworkAccessPoint();
        GameRegistry.registerBlock(accessPoint, "network_access_point");
        GameRegistry.registerTileEntity(TileNetworkAccessPoint.class, "factoryautomation:network_access_point");
        for (WirelessAEType type : WirelessAEType.values()) {
            if (!type.enabled()) continue;
            type.register();
            if (!type.bus()) GameRegistry.registerTileEntity(type.tileClass, "factoryautomation:" + type.registryName);
        }
        GameRegistry.registerTileEntity(TileWirelessBus.class, "factoryautomation:wireless_ae_bus");
    }

    public static void init() {
        RecipeSorter.register(
            "factoryautomation:wireless_reset",
            WirelessResetRecipe.class,
            RecipeSorter.Category.SHAPELESS,
            "after:minecraft:shapeless");
        for (int i = 0; i < HATCH_COUNT; i++) {
            if (GregTechAPI.METATILEENTITIES[firstId + i] != null) {
                throw new IllegalStateException(
                    "Wireless ME hatch ID " + (firstId + i)
                        + " is occupied. Configure registration.firstMetaTileId in factoryautomation-wireless.cfg.");
            }
        }
        ItemStack[] wireless = {
            new WirelessInputBus(firstId, false, "factoryautomation.wireless_input_bus", "Wireless ME Input Bus")
                .getStackForm(1),
            new WirelessInputBus(
                firstId + 1,
                true,
                "factoryautomation.wireless_advanced_input_bus",
                "Advanced Wireless ME Input Bus").getStackForm(1),
            new WirelessInputHatch(
                firstId + 2,
                false,
                "factoryautomation.wireless_input_hatch",
                "Wireless ME Fluid Input Hatch").getStackForm(1),
            new WirelessInputHatch(
                firstId + 3,
                true,
                "factoryautomation.wireless_advanced_input_hatch",
                "Advanced Wireless ME Fluid Input Hatch").getStackForm(1),
            new WirelessOutputBus(firstId + 4, "factoryautomation.wireless_output_bus", "Wireless ME Output Bus")
                .getStackForm(1),
            new WirelessOutputHatch(
                firstId + 5,
                "factoryautomation.wireless_output_hatch",
                "Wireless ME Fluid Output Hatch").getStackForm(1),
            new WirelessCraftingInput(
                firstId + 6,
                "factoryautomation.wireless_crafting_input_buffer",
                "Wireless Crafting Input Buffer (ME)",
                true).getStackForm(1),
            new WirelessCraftingInput(
                firstId + 7,
                "factoryautomation.wireless_crafting_input_bus",
                "Wireless Crafting Input Bus (ME)",
                false).getStackForm(1) };
        ItemStack[] originals = { ItemList.Hatch_Input_Bus_ME.get(1), ItemList.Hatch_Input_Bus_ME_Advanced.get(1),
            ItemList.Hatch_Input_ME.get(1), ItemList.Hatch_Input_ME_Advanced.get(1),
            ItemList.Hatch_Output_Bus_ME.get(1), ItemList.Hatch_Output_ME.get(1),
            ItemList.Hatch_CraftingInput_Bus_ME.get(1), ItemList.Hatch_CraftingInput_Bus_ME_ItemOnly.get(1) };
        // Provisional recipes preserve the original hatch's progression requirements.
        for (int i = 0; i < wireless.length; i++) {
            GameRegistry.addShapelessRecipe(wireless[i], originals[i], Items.ender_pearl, Items.redstone);
            GameRegistry.addRecipe(new WirelessResetRecipe(wireless[i], true));
        }
        GameRegistry.addRecipe(new WirelessResetRecipe(new ItemStack(accessPoint), false));
        GameRegistry.addShapedRecipe(
            new ItemStack(accessPoint),
            "IRI",
            "PEP",
            "IRI",
            'I',
            Items.iron_ingot,
            'R',
            Items.redstone,
            'P',
            Items.ender_pearl,
            'E',
            Items.comparator);
        for (WirelessAEType type : WirelessAEType.values()) {
            if (!type.enabled()) continue;
            GameRegistry.addRecipe(new WirelessResetRecipe(type.stack(), false));
            if (type.original() != null)
                GameRegistry.addShapelessRecipe(type.stack(), type.original(), Items.ender_pearl, Items.redstone);
        }
    }

    public static void postInit() {
        // AE2FC registers interface upgrades in postInit; our required-after dependency orders this after it.
        for (WirelessAEType type : WirelessAEType.values()) {
            if (type.enabled()) WirelessAEUpgrades.mirror(type.original(), type.stack());
        }
        AEApi.instance()
            .registries()
            .interfaceTerminal()
            .register(WirelessNativeTiles.Interface.class);
        // AE indexes machines by their concrete class, so the native hatch's terminal registration is insufficient.
        AEApi.instance()
            .registries()
            .interfaceTerminal()
            .register(WirelessCraftingInput.class);
        if (WirelessAEType.DUAL_INTERFACE.enabled()) AEApi.instance()
            .registries()
            .interfaceTerminal()
            .register(WirelessNativeTiles.DualInterface.class);
    }
}
