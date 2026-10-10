package dev.gtnh.factoryautomation.client;

import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.inventory.Container;
import net.minecraft.util.StatCollector;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.network.WirelessNetwork;
import dev.gtnh.factoryautomation.network.WirelessRequest;

@SideOnly(Side.CLIENT)
public final class WirelessNetworkButton extends GuiButton {

    private final Container container;
    private final Consumer<WirelessRequest> send;

    public WirelessNetworkButton(int x, int y, Container container) {
        this(x, y, container, WirelessNetwork::request);
    }

    WirelessNetworkButton(int x, int y, Container container, Consumer<WirelessRequest> send) {
        super(512, x, y, 64, 20, StatCollector.translateToLocal("factoryautomation.wireless.select_network"));
        this.container = container;
        this.send = send;
    }

    @Override
    public boolean mousePressed(Minecraft mc, int x, int y) {
        boolean pressed = super.mousePressed(mc, x, y);
        // Forge assigns windowId after initGui, so the constructor's value is still zero.
        if (pressed)
            send.accept(new WirelessRequest(container.windowId, WirelessRequest.OPEN_SELECTOR, 0, "", "", 0, ""));
        return pressed;
    }
}
