package dev.gtnh.factoryautomation.vacuum;

import java.io.File;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.config.Configuration;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;

public final class WirelessVacuumContent {

    private static int firstId;

    private WirelessVacuumContent() {}

    public static void preInit(File directory) {
        Configuration config = new Configuration(new File(directory, "factoryautomation-vacuum.cfg"));
        config.load();
        firstId = config.getInt(
            "firstMetaTileId",
            "registration",
            31930,
            1,
            32766,
            "Two consecutive GT IDs. Do not change in an existing world.");
        config.save();
        if (firstId + 2 > GregTechAPI.METATILEENTITIES.length)
            throw new IllegalStateException("Wireless vacuum conveyor GT ID range overflows: " + firstId);
    }

    public static void init() {
        for (int offset = 0; offset < 2; offset++) {
            if (GregTechAPI.METATILEENTITIES[firstId + offset] != null) throw new IllegalStateException(
                "Wireless vacuum conveyor GT ID is occupied: " + (firstId + offset)
                    + ". Configure registration.firstMetaTileId in factoryautomation-vacuum.cfg.");
        }
        ItemStack input = new WirelessVacuumInput(
            firstId,
            "factoryautomation.wireless_vacuum_input",
            "Wireless Vacuum Conveyor Input").getStackForm(1);
        ItemStack output = new WirelessVacuumOutput(
            firstId + 1,
            "factoryautomation.wireless_vacuum_output",
            "Wireless Vacuum Conveyor Output").getStackForm(1);
        GameRegistry
            .addShapelessRecipe(input, ItemList.Hatch_VacuumConveyor_Input.get(1), Items.ender_pearl, Items.redstone);
        GameRegistry
            .addShapelessRecipe(output, ItemList.Hatch_VacuumConveyor_Output.get(1), Items.ender_pearl, Items.redstone);
    }

    static String[] description(boolean input) {
        return new String[] {
            StatCollector.translateToLocal("factoryautomation.vacuum." + (input ? "input" : "output")),
            StatCollector.translateToLocal("factoryautomation.vacuum.pair"),
            StatCollector.translateToLocal("factoryautomation.vacuum.scope"),
            StatCollector.translateToLocal("factoryautomation.vacuum.unpainted"),
            StatCollector.translateToLocal("factoryautomation.vacuum.outputs"),
            StatCollector.translateToLocal("factoryautomation.vacuum.loaded") };
    }
}
