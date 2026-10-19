package dev.gtnh.factoryautomation.client;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

import appeng.client.gui.widgets.MEGuiTextField;

/** One inventory browser per client player, shared by factory pages and scoped to their connection. */
public final class TerminalViewState {

    private static final Map<EntityPlayer, TerminalViewState> PLAYERS = new WeakHashMap<>();
    private String search;
    private int scroll;

    private TerminalViewState(String search) {
        this.search = search;
    }

    public static TerminalViewState restore(MEGuiTextField field) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        TerminalViewState view = PLAYERS.computeIfAbsent(player, ignored -> new TerminalViewState(field.getText()));
        field.setText(view.search);
        return view;
    }

    public void save(MEGuiTextField field, int scroll) {
        search = field.getText();
        this.scroll = Math.max(0, scroll);
    }

    public void saveSearch(MEGuiTextField field) {
        if (!search.equals(field.getText())) scroll = 0;
        search = field.getText();
    }

    public int scroll() {
        return scroll;
    }
}
