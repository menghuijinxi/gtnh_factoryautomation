package dev.gtnh.factoryautomation.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.gui.GuiWebAccount;

/** A configurable fallback for packs without ServerUtilities; unbound by default. */
@SideOnly(Side.CLIENT)
public final class WebAccountKey {

    private final KeyBinding key = new KeyBinding(
        "factoryautomation.webaccount.key",
        Keyboard.KEY_NONE,
        "Factory Automation");

    public static void init() {
        WebAccountKey listener = new WebAccountKey();
        ClientRegistry.registerKeyBinding(listener.key);
        FMLCommonHandler.instance()
            .bus()
            .register(listener);
    }

    @SubscribeEvent
    public void press(InputEvent.KeyInputEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (key.isPressed() && mc.thePlayer != null && mc.theWorld != null && mc.currentScreen == null)
            mc.displayGuiScreen(new GuiWebAccount(null));
    }
}
