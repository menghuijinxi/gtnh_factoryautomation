package dev.gtnh.portprobe.catalog;

import net.minecraft.item.ItemBlock;

import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebResources;

/** Resource mapping is shared catalog functionality, independent of the AE web block. */
public final class AppliedEnergisticsWeb {

    private AppliedEnergisticsWeb() {}

    public static void register() {
        WebCatalog.registerIcons(stack -> {
            String registry = String.valueOf(net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem()));
            if (!registry.startsWith("appliedenergistics2:")) return null;
            String name = stack.getUnlocalizedName()
                .replace("item.appliedenergistics2.", "")
                .replace("tile.appliedenergistics2.", "");
            boolean block = stack.getItem() instanceof ItemBlock;
            return new WebResources.Sprite(
                "assets/appliedenergistics2/textures/" + (block ? "blocks/" : "items/") + name + ".png",
                "assets/appliedenergistics2/textures/blocks/" + name + ".png",
                null,
                0xffffff,
                block);
        });
    }
}
