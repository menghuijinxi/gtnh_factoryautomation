package dev.gtnh.factoryautomation.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.gui.GuiWebAccount;
import serverutils.events.client.CustomClickEvent;

@SideOnly(Side.CLIENT)
public final class WebAccountSidebar {

    @SubscribeEvent
    public void click(CustomClickEvent event) {
        if (!new ResourceLocation("factoryautomation", "web_account").equals(event.getID())) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null && mc.theWorld != null) mc.displayGuiScreen(new GuiWebAccount(mc.currentScreen));
    }
}
