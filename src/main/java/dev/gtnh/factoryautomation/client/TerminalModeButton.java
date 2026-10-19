package dev.gtnh.factoryautomation.client;

import com.glodblock.github.client.gui.GuiFCImgButton;

import dev.gtnh.factoryautomation.ae.terminal.TerminalMode;

/** Uses the universal wireless terminal's native icon button and tooltip handling. */
public final class TerminalModeButton extends GuiFCImgButton {

    public final TerminalMode mode;

    public TerminalModeButton(int x, int y, TerminalMode mode) {
        super(x, y, setting(mode), "YES");
        this.mode = mode;
    }

    private static String setting(TerminalMode mode) {
        return switch (mode) {
            case CRAFTING -> "CRAFT_TEM";
            case PATTERN -> "PATTERN_TEM";
            case EXPANDED -> "PATTERN_EX_TEM";
            case INTERFACE -> "INTERFACE_TEM";
            case INVENTORY -> "LEVEL_TEM";
        };
    }

    @Override
    public String getMessage() {
        return TerminalPanel.text("mode." + mode.name());
    }
}
