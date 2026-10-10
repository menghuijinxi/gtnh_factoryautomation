package dev.gtnh.factoryautomation.client;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;

import org.junit.Test;

import dev.gtnh.factoryautomation.network.WirelessRequest;

public class WirelessNetworkButtonTest {

    @Test
    public void clickUsesWindowAssignedAfterGuiInitializationAndTracksLaterChanges() {
        Container container = new EmptyContainer();
        List<WirelessRequest> sent = new ArrayList<>();
        WirelessNetworkButton button = new WirelessNetworkButton(100, 50, container, sent::add);
        assertEquals(0, container.windowId);
        // Reproduce FML OpenGuiHandler: initialize screen first, assign the server's window afterwards.
        container.windowId = 17;
        assertTrue(button.mousePressed(null, 101, 51));
        assertEquals(1, sent.size());
        assertEquals(17, sent.get(0).window);
        assertEquals(WirelessRequest.OPEN_SELECTOR, sent.get(0).action);
        container.windowId = 18;
        assertTrue(button.mousePressed(null, 101, 51));
        assertEquals(18, sent.get(1).window);
    }

    @Test
    public void disabledHiddenAndOutsideClicksDoNotSendRequests() {
        List<WirelessRequest> sent = new ArrayList<>();
        WirelessNetworkButton button = new WirelessNetworkButton(100, 50, new EmptyContainer(), sent::add);
        assertFalse(button.mousePressed(null, 99, 51));
        assertFalse(button.mousePressed(null, 164, 51));
        button.enabled = false;
        assertFalse(button.mousePressed(null, 101, 51));
        button.enabled = true;
        button.visible = false;
        assertFalse(button.mousePressed(null, 101, 51));
        assertTrue(sent.isEmpty());
    }

    private static final class EmptyContainer extends Container {

        @Override
        public boolean canInteractWith(EntityPlayer player) {
            return true;
        }
    }
}
