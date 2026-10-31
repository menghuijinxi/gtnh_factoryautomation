package dev.gtnh.factoryautomation.client;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.network.ToolBagNetwork;
import dev.gtnh.factoryautomation.network.ToolBagRequest;
import dev.gtnh.factoryautomation.network.ToolBagSnapshot;
import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;
import dev.gtnh.factoryautomation.toolbag.ToolBagSession;

@SideOnly(Side.CLIENT)
public final class ToolBagClient {

    private final KeyBinding wheelKey = new KeyBinding(
        "key.factoryautomation.tool_bag",
        Keyboard.KEY_R,
        "key.categories.factoryautomation");
    private final Queue<ToolBagSnapshot> incoming = new ConcurrentLinkedQueue<>();
    private boolean wasPressed;
    private int nextRequest;
    private int openRequest = -1;
    private int openSlot;
    private Integer releasedSelection;
    private ToolBagSnapshot reply;

    public ToolBagClient() {
        ClientRegistry.registerKeyBinding(wheelKey);
    }

    public String keyName() {
        return GameSettings.getKeyDisplayString(wheelKey.getKeyCode());
    }

    public boolean keyDown() {
        int code = wheelKey.getKeyCode();
        return code > 0 ? Keyboard.isKeyDown(code) : code < 0 && Mouse.isButtonDown(code + 100);
    }

    public void receive(ToolBagSnapshot snapshot) {
        incoming.add(snapshot);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) {
            incoming.clear();
            openRequest = -1;
            releasedSelection = null;
            reply = null;
            wasPressed = false;
            return;
        }
        ToolBagSnapshot snapshot;
        while ((snapshot = incoming.poll()) != null) {
            ToolBagRuntime.applySnapshot(mc.thePlayer, snapshot.session());
            if (snapshot.request != openRequest || snapshot.bag == null) continue;
            reply = snapshot;
            if (mc.currentScreen instanceof ToolBagRadialScreen wheel && wheel.request() == openRequest)
                wheel.receive(snapshot);
            if (releasedSelection != null) sendSelection();
        }
        boolean down = keyDown();
        // A recreated player can briefly lack the session snapshot. Let the server validate its marked item.
        if (down && !wasPressed
            && mc.currentScreen == null
            && !mc.thePlayer.isDead
            && (ToolBagRuntime.hasHeldBag(mc.thePlayer) || ToolBagSession.isEquipped(mc.thePlayer.getHeldItem()))) {
            openSlot = mc.thePlayer.inventory.currentItem;
            if (Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)) {
                ToolBagNetwork.request(new ToolBagRequest(ToolBagRequest.INVENTORY, 0, openSlot, -1, ""));
            } else {
                openRequest = ++nextRequest;
                releasedSelection = null;
                reply = null;
                if (mc.thePlayer.isUsingItem()) mc.playerController.onStoppedUsingItem(mc.thePlayer);
                ItemStack held = mc.thePlayer.getHeldItem();
                ToolBagSession session = ToolBagRuntime.session(mc.thePlayer);
                ItemStack bag = ToolBagContents.isBag(held) ? held : session == null ? null : session.bag;
                ToolBagSnapshot initial = new ToolBagSnapshot(
                    openRequest,
                    "",
                    openSlot,
                    bag,
                    session,
                    session == null ? null : held);
                ToolBagNetwork.request(new ToolBagRequest(ToolBagRequest.QUERY, openRequest, openSlot, -1, ""));
                mc.displayGuiScreen(new ToolBagRadialScreen(this, initial));
            }
        }
        wasPressed = down;
    }

    public void release(int request, int selection) {
        if (request != openRequest) return;
        releasedSelection = selection;
        // A short tap may finish before the server's first response. Keep the choice until its validated ticket
        // arrives.
        if (reply != null) sendSelection();
    }

    private void sendSelection() {
        ToolBagNetwork
            .request(new ToolBagRequest(ToolBagRequest.SELECT, openRequest, openSlot, releasedSelection, reply.ticket));
        openRequest = -1;
        releasedSelection = null;
        reply = null;
    }

    public void cancel(int request) {
        if (request != openRequest) return;
        openRequest = -1;
        releasedSelection = null;
        reply = null;
    }

    @SubscribeEvent
    public void tooltip(ItemTooltipEvent event) {
        if (!ToolBagSession.isEquipped(event.itemStack)) return;
        event.toolTip.add(
            net.minecraft.util.StatCollector
                .translateToLocalFormatted("factoryautomation.tool_bag.active_help", keyName(), keyName()));
    }
}
