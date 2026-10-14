package dev.gtnh.aechinesenumbers.client;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import dev.gtnh.aechinesenumbers.CommonProxy;
import dev.gtnh.aechinesenumbers.TooltipTextFormat;

public final class ClientProxy extends CommonProxy {

    @Override
    public void initialize() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void formatTooltip(ItemTooltipEvent event) {
        for (int i = 1; i < event.toolTip.size(); i++) {
            event.toolTip.set(i, TooltipTextFormat.formatLine(event.toolTip.get(i)));
        }
    }
}
