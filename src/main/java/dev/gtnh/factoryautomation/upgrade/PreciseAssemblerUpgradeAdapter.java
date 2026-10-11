package dev.gtnh.factoryautomation.upgrade;

import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

import com.gtnewhorizon.structurelib.ChannelDescription;

import goodgenerator.loader.Loaders;
import gregtech.common.misc.GTStructureChannels;

/** The precise assembler's unit-casing channel spans two distinct world blocks in GT 5.09.54.183. */
final class PreciseAssemblerUpgradeAdapter {

    private static final String FAMILY = "structure-channel:unit_casing";

    private PreciseAssemblerUpgradeAdapter() {}

    static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets) {
        ChannelDescription description = ChannelDescription.getAll()
            .get(GTStructureChannels.PRASS_UNIT_CASING.get());
        if (description == null) return;
        append(entries, targets, Loaders.impreciseUnitCasing, Loaders.preciseUnitCasing, description.getItems());
    }

    static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets, Block imprecise, Block precise,
        Map<ItemStack, Integer> registrations) {
        appendBlock(entries, targets, imprecise, registrations, 0);
        // Loaders registers meta 4 as an indicator, but the block and MTEPreciseAssembler's structure
        // contain only meta 0..3 (Mk-I..Mk-IV). Do not create an unobtainable Mk-V target.
        appendBlock(entries, targets, precise, registrations, 3);
    }

    private static void appendBlock(List<UpgradeEntry> entries, Map<String, ItemStack> targets, Block block,
        Map<ItemStack, Integer> registrations, int highestMeta) {
        if (block == null) return;
        String registryName = Block.blockRegistry.getNameForObject(block);
        if (registryName == null) return;
        for (Map.Entry<Integer, Integer> variant : StructureChannelBlocks.tiers(block, registrations)
            .entrySet()) {
            int meta = variant.getKey();
            if (meta > highestMeta) continue;
            int tier = variant.getValue();
            String key = TieredBlockFamily.key(registryName, meta);
            entries.add(new UpgradeEntry(key, FAMILY, tier, "T" + (tier - 1)));
            targets.put(key, new ItemStack(block, 1, meta));
        }
    }
}
