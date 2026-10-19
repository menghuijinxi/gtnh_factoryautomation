package dev.gtnh.factoryautomation.client;

import net.minecraftforge.client.event.GuiScreenEvent;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

public final class TerminalClient {

    @SubscribeEvent
    public void draw(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (event.gui instanceof TerminalScreen screen && screen.factoryautomation$panel() != null)
            screen.factoryautomation$panel()
                .draw(event.mouseX, event.mouseY);
    }
}
