package dev.gtnh.factoryautomation.upgrade;

import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.structure.ITierConverter;

import goodgenerator.blocks.tileEntity.MTEFuelRefineFactoryLegacy;

/** The refinery's native structure API defines one coil family spanning four different blocks. */
final class FieldRestrictionCoilUpgradeAdapter {

    private static final String FAMILY = "field-restriction-coil:goodgenerator";

    private FieldRestrictionCoilUpgradeAdapter() {}

    static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets) {
        append(
            entries,
            targets,
            MTEFuelRefineFactoryLegacy.getAllFieldCoilTiers(),
            MTEFuelRefineFactoryLegacy.fieldCoilTierConverter());
    }

    static void append(List<UpgradeEntry> entries, Map<String, ItemStack> targets, List<Pair<Block, Integer>> variants,
        ITierConverter<Integer> tierLookup) {
        for (Pair<Block, Integer> variant : variants) {
            if (variant == null || variant.getLeft() == null || variant.getRight() == null) continue;
            Block block = variant.getLeft();
            int meta = variant.getRight();
            Item item = Item.getItemFromBlock(block);
            String name = Block.blockRegistry.getNameForObject(block);
            if (name == null || !(item instanceof ItemBlock)
                || meta < 0
                || meta == OreDictionary.WILDCARD_VALUE
                || ((ItemBlock) item).getMetadata(meta) != meta
                || block.hasTileEntity(meta)) continue;
            Integer tier = tierLookup.convert(block, meta);
            if (tier == null || tier <= 0) continue;
            String key = TieredBlockFamily.key(name, meta);
            entries.add(new UpgradeEntry(key, FAMILY, tier, "T" + tier));
            targets.put(key, new ItemStack(item, 1, meta));
        }
    }
}
