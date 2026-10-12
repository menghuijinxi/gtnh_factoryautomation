package dev.gtnh.factoryautomation.upgrade;

import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

import com.gtnewhorizon.structurelib.ChannelDescription;

import goodgenerator.loader.Loaders;
import gregtech.api.GregTechAPI;
import gregtech.common.blocks.BlockCyclotronCoils;
import gregtech.common.misc.GTStructureChannels;

/** Version-pinned reads of the same indicator registry used by StructureLib's hologram projector. */
final class StructureChannelUpgradeAdapter {

    private StructureChannelUpgradeAdapter() {}

    static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets, IntFunction<String> voltageName) {
        append(
            entries,
            targets,
            GTStructureChannels.PIPE_CASING,
            GregTechAPI.sBlockCasings2,
            null,
            StructureChannelUpgradeAdapter::structuralGrade);
        append(
            entries,
            targets,
            GTStructureChannels.ITEM_PIPE_CASING,
            GregTechAPI.sBlockCasings11,
            null,
            StructureChannelUpgradeAdapter::structuralGrade);
        append(
            entries,
            targets,
            GTStructureChannels.COMPONENT_ASSEMBLYLINE_CASING,
            Loaders.componentAssemblylineCasing,
            null,
            voltageName);
        if (GregTechAPI.sSolenoidCoilCasings instanceof BlockCyclotronCoils) {
            BlockCyclotronCoils solenoids = (BlockCyclotronCoils) GregTechAPI.sSolenoidCoilCasings;
            append(entries, targets, GTStructureChannels.SOLENOID, solenoids, solenoids::getVoltageTier, voltageName);
        }
    }

    private static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets, GTStructureChannels channel,
        Block block, IntFunction<Integer> tierLookup, IntFunction<String> gradeName) {
        if (block == null) return;
        // getAll() is read-only; get() would create a missing channel and mutate StructureLib's registry.
        ChannelDescription description = ChannelDescription.getAll()
            .get(channel.get());
        String registryName = Block.blockRegistry.getNameForObject(block);
        if (description == null || registryName == null) return;
        Map<Integer, Integer> tiers = StructureChannelBlocks.tiers(block, description.getItems());
        Map<Integer, UpgradeEntry> variants = TieredBlockFamily
            .entries(registryName, tiers.keySet(), tierLookup == null ? tiers::get : tierLookup, gradeName);
        for (Map.Entry<Integer, UpgradeEntry> variant : variants.entrySet()) {
            UpgradeEntry entry = variant.getValue();
            entries.add(entry);
            targets.put(entry.getKey(), new ItemStack(block, 1, variant.getKey()));
        }
    }

    private static String structuralGrade(int tier) {
        return "T" + tier;
    }
}
