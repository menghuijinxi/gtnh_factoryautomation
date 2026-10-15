package dev.gtnh.factoryautomation.assembly;

import java.io.File;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.config.Configuration;

import appeng.api.AEApi;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;

public final class AssemblyContent {

    private static int firstId;

    private AssemblyContent() {}

    public static void preInit(File directory) {
        Configuration config = new Configuration(new File(directory, "factoryautomation-assembly.cfg"));
        config.load();
        firstId = config.getInt(
            "firstMetaTileId",
            "registration",
            31920,
            1,
            32762,
            "Five consecutive GT IDs. Do not change in an existing world.");
        config.save();
        if (firstId + 5 > GregTechAPI.METATILEENTITIES.length)
            throw new IllegalStateException("Assembly dispatch ID range overflows");
    }

    public static void init() {
        for (int i = 0; i < 5; i++) if (GregTechAPI.METATILEENTITIES[firstId + i] != null)
            throw new IllegalStateException("Assembly dispatch GT ID is occupied: " + (firstId + i));
        ItemStack controller = new AssemblyDispatchController(
            firstId,
            "factoryautomation.assembly_controller",
            "Wireless Assembly Dispatch Controller").getStackForm(1);
        ItemStack patterns = new AssemblyPatternInput(
            firstId + 1,
            "factoryautomation.assembly_pattern_input",
            "Wireless Assembly Pattern Input").getStackForm(1);
        ItemStack port = new AssemblyDispatchPort(
            firstId + 2,
            "factoryautomation.assembly_dispatch_port",
            "Wireless Assembly Dispatch Port").getStackForm(1);
        ItemStack bus = new AssemblyInputBus(
            firstId + 3,
            "factoryautomation.assembly_input_bus",
            "Wireless Assembly Input Bus").getStackForm(1);
        ItemStack fluid = new AssemblyInputHatch(
            firstId + 4,
            "factoryautomation.assembly_input_hatch",
            "Wireless Assembly Fluid Input Hatch").getStackForm(1);
        // Accessible initial recipes: the pattern input never requires an expensive native crafting input buffer.
        for (ItemStack aeInterface : AEApi.instance()
            .definitions()
            .blocks()
            .iface()
            .maybeStack(1)
            .asSet()) {
            GameRegistry.addShapelessRecipe(
                patterns,
                aeInterface,
                ItemList.Hatch_Input_Bus_IV.get(1),
                Items.ender_pearl,
                Items.comparator);
            GameRegistry.addShapelessRecipe(
                controller,
                aeInterface,
                ItemList.Hull_IV.get(1),
                Items.comparator,
                Items.ender_pearl);
        }
        GameRegistry.addShapelessRecipe(port, ItemList.Hatch_Input_Bus_ME.get(1), Items.comparator, Items.ender_pearl);
        GameRegistry.addShapelessRecipe(
            bus,
            ItemList.Hatch_Input_Bus_ME.get(1),
            Items.ender_pearl,
            Items.redstone,
            Items.comparator);
        GameRegistry.addShapelessRecipe(
            fluid,
            ItemList.Hatch_Input_ME.get(1),
            Items.ender_pearl,
            Items.redstone,
            Items.comparator);
    }

    public static void postInit() {
        AEApi.instance()
            .registries()
            .interfaceTerminal()
            .register(AssemblyPatternInput.class);
    }
}
