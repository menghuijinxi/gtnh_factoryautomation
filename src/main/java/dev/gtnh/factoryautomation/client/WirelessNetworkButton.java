package dev.gtnh.factoryautomation.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.StatCollector;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.network.WirelessNetwork;
import dev.gtnh.factoryautomation.network.WirelessRequest;

@SideOnly(Side.CLIENT)
public final class WirelessNetworkButton extends GuiButton {

    private final int window;

    public WirelessNetworkButton(int x, int y, int window) {
        super(512, x, y, 64, 20, StatCollector.translateToLocal("factoryautomation.wireless.select_network"));
        this.window = window;
    }

    @Override
    public boolean mousePressed(Minecraft mc, int x, int y) {
        boolean pressed = super.mousePressed(mc, x, y);
        if (pressed)
            WirelessNetwork.request(new WirelessRequest(window, WirelessRequest.OPEN_SELECTOR, 0, "", "", 0, ""));
        return pressed;
    }
}
