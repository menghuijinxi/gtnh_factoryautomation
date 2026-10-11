package dev.gtnh.factoryautomation.upgrade;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

import goodgenerator.loader.Loaders;
import goodgenerator.util.ItemRefer;

/** LES has no channel indicators in GT 5.09.54.183; its four native item references define the grades. */
final class EssentiaCellUpgradeAdapter {

    private EssentiaCellUpgradeAdapter() {}

    static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets) {
        Block block = Loaders.essentiaCell;
        // This block is only registered when Thaumcraft is present. Do not resolve absent item references.
        if (block == null || !(Item.getItemFromBlock(block) instanceof ItemBlock)) return;
        append(
            entries,
            targets,
            block,
            Arrays.asList(
                ItemRefer.Essentia_Cell_T1.get(1),
                ItemRefer.Essentia_Cell_T2.get(1),
                ItemRefer.Essentia_Cell_T3.get(1),
                ItemRefer.Essentia_Cell_T4.get(1)));
    }

    static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets, Block block,
        List<ItemStack> nativeTiers) {
        if (block == null) return;
        String registryName = Block.blockRegistry.getNameForObject(block);
        if (registryName == null) return;
        Map<ItemStack, Integer> registrations = new LinkedHashMap<>();
        for (int tier = 0; tier < nativeTiers.size(); tier++) {
            // Native T1..T4 correspond to LES pTier 0..3; the item supplies its actual placement metadata.
            registrations.put(nativeTiers.get(tier), tier + 1);
        }
        Map<Integer, Integer> tiers = StructureChannelBlocks.tiers(block, registrations);
        for (Map.Entry<Integer, UpgradeEntry> variant : TieredBlockFamily
            .entries(registryName, tiers.keySet(), tiers::get, tier -> "T" + tier)
            .entrySet()) {
            UpgradeEntry entry = variant.getValue();
            entries.add(entry);
            targets.put(entry.getKey(), new ItemStack(block, 1, variant.getKey()));
        }
    }
}
