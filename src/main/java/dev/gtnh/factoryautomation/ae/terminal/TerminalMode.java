package dev.gtnh.factoryautomation.ae.terminal;

import appeng.core.sync.GuiBridge;

public enum TerminalMode {

    CRAFTING(GuiBridge.GUI_CRAFTING_TERMINAL),
    PATTERN(GuiBridge.GUI_PATTERN_TERMINAL),
    EXPANDED(GuiBridge.GUI_PATTERN_TERMINAL_EX),
    INTERFACE(GuiBridge.GUI_INTERFACE_TERMINAL),
    INVENTORY(GuiBridge.GUI_ME);

    public final GuiBridge gui;

    TerminalMode(GuiBridge gui) {
        this.gui = gui;
    }

}
