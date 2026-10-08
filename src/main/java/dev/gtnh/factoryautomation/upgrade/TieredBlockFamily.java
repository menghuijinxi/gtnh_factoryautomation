package dev.gtnh.factoryautomation.upgrade;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntFunction;

/** Converts explicitly registered variants and a mod's tier API into a separate family per world block. */
final class TieredBlockFamily {

    private TieredBlockFamily() {}

    static Map<Integer, UpgradeEntry> entries(String registryName, Iterable<Integer> registeredMetadata,
        IntFunction<Integer> tierLookup, IntFunction<String> gradeName) {
        Map<Integer, UpgradeEntry> entries = new LinkedHashMap<>();
        String family = "tiered-block:" + registryName;
        for (Integer meta : registeredMetadata) {
            if (meta == null) continue;
            Integer tier = tierLookup.apply(meta);
            if (tier == null) continue;
            entries.put(meta, new UpgradeEntry(key(registryName, meta), family, tier, gradeName.apply(tier)));
        }
        return entries;
    }

    static String key(String registryName, int meta) {
        return "block:" + registryName + "@" + meta;
    }
}
