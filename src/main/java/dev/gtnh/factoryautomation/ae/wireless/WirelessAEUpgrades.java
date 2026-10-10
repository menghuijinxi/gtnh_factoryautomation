package dev.gtnh.factoryautomation.ae.wireless;

import java.util.Map;

import net.minecraft.item.ItemStack;

import appeng.api.config.Upgrades;
import appeng.util.Platform;

/** AE validates upgrade slots against the proxy's machine item, including our full-block replacements. */
final class WirelessAEUpgrades {

    private WirelessAEUpgrades() {}

    static void mirror(ItemStack original, ItemStack wireless) {
        if (original == null || original.getItem() == null || wireless == null || wireless.getItem() == null) return;
        for (Upgrades upgrade : Upgrades.values()) {
            int maximum = 0;
            for (Map.Entry<ItemStack, Integer> entry : upgrade.getSupported()
                .entrySet()) {
                if (Platform.isSameItem(original, entry.getKey())) {
                    maximum = entry.getValue();
                    break;
                }
            }
            // Register after iteration: this is the same map used to find the native device's limit.
            if (maximum > 0) upgrade.registerItem(wireless.copy(), maximum);
        }
    }
}
