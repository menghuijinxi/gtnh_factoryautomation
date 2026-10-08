package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.cropsnh.blocks.abstracts.CropsNHBlockIndustrialFarmTiredComponent;

/** Optional adapter for the registered, stateless industrial-farm components in CropsNH 2.0.129. */
final class CropsNHUpgradeAdapter {

    private CropsNHUpgradeAdapter() {}

    static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets, IntFunction<String> gradeName) {
        for (Object registered : Block.blockRegistry) {
            if (!(registered instanceof CropsNHBlockIndustrialFarmTiredComponent)) continue;
            CropsNHBlockIndustrialFarmTiredComponent block = (CropsNHBlockIndustrialFarmTiredComponent) registered;
            Item item = Item.getItemFromBlock(block);
            if (!(item instanceof ItemBlock)) continue;
            String name = Block.blockRegistry.getNameForObject(block);
            if (name == null) continue;
            List<Integer> metadata = new ArrayList<>();
            for (Pair<Block, Integer> variant : block.getStructureBlocks()) {
                // A component's structure list identifies this block's actual registered item variants.
                if (variant == null || variant.getLeft() != block || variant.getRight() == null) continue;
                int meta = variant.getRight();
                if (((ItemBlock) item).getMetadata(meta) != meta || block.hasTileEntity(meta)) continue;
                metadata.add(meta);
            }
            Map<Integer, UpgradeEntry> variants = TieredBlockFamily.entries(name, metadata, block::getTier, gradeName);
            for (Map.Entry<Integer, UpgradeEntry> variant : variants.entrySet()) {
                // Keep material identity separate from voltage grade; never synthesize metadata + 1.
                UpgradeEntry entry = variant.getValue();
                entries.add(entry);
                targets.put(entry.getKey(), new ItemStack(item, 1, variant.getKey()));
            }
        }
    }
}
