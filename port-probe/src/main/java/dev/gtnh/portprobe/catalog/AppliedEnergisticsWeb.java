package dev.gtnh.portprobe.catalog;

import net.minecraft.item.ItemBlock;

import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebResources;

/** Resource mapping is shared catalog functionality, independent of the AE web block. */
public final class AppliedEnergisticsWeb {

    private AppliedEnergisticsWeb() {}

    public static void register() {
        WebCatalog.registerNames(stack -> {
            String registry = String.valueOf(net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem()));
            if (!registry.startsWith("ae2fc:")) return null;
            String key = fluidCraftName(registry.substring(registry.indexOf(':') + 1), stack.getItemDamage());
            String name = WebResources.name("item." + key, null);
            // These placeholders are formatting colors, not material names or capacities.
            return name == null ? null : name.replace("%s", "");
        });
        WebCatalog.registerIcons(stack -> {
            String registry = String.valueOf(net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem()));
            if (registry.startsWith("ae2fc:")) {
                String name = fluidCraftName(registry.substring(registry.indexOf(':') + 1), stack.getItemDamage());
                return new WebResources.Sprite(
                    "assets/ae2fc/textures/items/" + name + ".png",
                    null,
                    null,
                    0xffffff,
                    false);
            }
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

    static String fluidCraftName(String registryName, int meta) {
        String name = registryName.replaceFirst("^(fluid_storage|multi_fluid_storage)([0-9]+)$", "$1.$2");
        if (name.equals("fluid_part") || name.equals("fluid_storage_housing")) name += "." + meta;
        return name;
    }
}
