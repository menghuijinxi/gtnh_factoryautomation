package dev.gtnh.factoryautomation.upgrade;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

import kekztech.common.Blocks;
import kekztech.common.tileentities.MTETankTFFT.Field;

/** TFFT's structure and item tooltip map Field.VALUES to storage metadata; meta 0 is a separate casing. */
final class TFFTUpgradeAdapter {

    private TFFTUpgradeAdapter() {}

    static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets) {
        append(entries, targets, Blocks.tfftStorageField);
    }

    static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets, Block block) {
        if (block == null) return;
        Item item = Item.getItemFromBlock(block);
        String registryName = Block.blockRegistry.getNameForObject(block);
        if (!(item instanceof ItemBlock) || registryName == null) return;
        Map<ItemStack, Integer> registrations = new LinkedHashMap<>();
        for (Field field : Field.VALUES) {
            // This is the pinned machine's explicit enum-to-metadata contract, not an inferred meta+1 upgrade.
            int meta = field.ordinal() + 1;
            registrations.put(new ItemStack(item, 1, meta), meta);
        }
        Map<Integer, Integer> tiers = StructureChannelBlocks.tiers(block, registrations);
        for (UpgradeEntry entry : TieredBlockFamily
            .entries(registryName, tiers.keySet(), tiers::get, tier -> Field.VALUES[tier - 1].name())
            .values()) {
            entries.add(entry);
            targets.put(entry.getKey(), new ItemStack(item, 1, entry.getTier()));
        }
    }
}
