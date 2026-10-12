package dev.gtnh.factoryautomation.ae.web;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import appeng.parts.reporting.PartPatternTerminal;
import appeng.parts.reporting.PartPatternTerminalEx;
import appeng.tile.inventory.InvOperation;

/** Native-sized draft inventories without a placed cable-bus host or save callbacks. */
final class AeWebDraftTerminal {

    private AeWebDraftTerminal() {}

    static PartPatternTerminal create(boolean expanded, ItemStack icon) {
        if (expanded) return new PartPatternTerminalEx(icon) {

            @Override
            public void saveAEStackInv() {}

            @Override
            public void onChangeInventory(IInventory inventory, int slot, InvOperation operation, ItemStack removed,
                ItemStack added) {}
        };
        return new PartPatternTerminal(icon) {

            @Override
            public void saveAEStackInv() {}

            @Override
            public void onChangeInventory(IInventory inventory, int slot, InvOperation operation, ItemStack removed,
                ItemStack added) {}
        };
    }
}
