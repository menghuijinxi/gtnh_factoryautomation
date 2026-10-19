package dev.gtnh.factoryautomation.ae.terminal;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import appeng.api.AEApi;
import cpw.mods.fml.common.registry.GameRegistry;

public final class TerminalContent {

    public static ItemFactoryTerminal part;
    public static ItemFactoryWirelessTerminal wireless;

    private TerminalContent() {}

    public static void preInit() {
        part = new ItemFactoryTerminal();
        GameRegistry.registerItem(part, "factory_terminal_part");
        wireless = new ItemFactoryWirelessTerminal();
        GameRegistry.registerItem(wireless, "factory_wireless_terminal");
    }

    public static void init() {
        var parts = AEApi.instance()
            .definitions()
            .parts();
        ItemStack crafting = parts.craftingTerminal()
            .maybeStack(1)
            .orNull();
        ItemStack pattern = parts.patternTerminal()
            .maybeStack(1)
            .orNull();
        ItemStack expanded = parts.patternTerminalEx()
            .maybeStack(1)
            .orNull();
        ItemStack interfaces = parts.interfaceTerminal()
            .maybeStack(1)
            .orNull();
        if (crafting != null && pattern != null && expanded != null && interfaces != null) GameRegistry
            .addShapelessRecipe(new ItemStack(part), crafting, pattern, expanded, interfaces, Items.comparator);
        for (ItemStack base : AEApi.instance()
            .definitions()
            .items()
            .wirelessTerminal()
            .maybeStack(1)
            .asSet()) {
            GameRegistry.addShapelessRecipe(new ItemStack(wireless), new ItemStack(part), base);
        }
    }
}
