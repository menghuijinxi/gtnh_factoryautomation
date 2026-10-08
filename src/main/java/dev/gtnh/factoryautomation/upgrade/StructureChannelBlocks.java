package dev.gtnh.factoryautomation.upgrade;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

/** Only exact, stateless block registrations can supply executable targets for a reviewed channel. */
final class StructureChannelBlocks {

    private StructureChannelBlocks() {}

    static Map<Integer, Integer> tiers(Block expectedBlock, Map<ItemStack, Integer> registrations) {
        Map<Integer, Integer> tiers = new LinkedHashMap<>();
        for (Map.Entry<ItemStack, Integer> registration : registrations.entrySet()) {
            ItemStack stack = registration.getKey();
            Integer tier = registration.getValue();
            if (stack == null || !(stack.getItem() instanceof ItemBlock)
                || tier == null
                || tier <= 0
                || stack.hasTagCompound()
                || Block.getBlockFromItem(stack.getItem()) != expectedBlock) continue;
            int meta = stack.getItemDamage();
            if (meta < 0 || meta == OreDictionary.WILDCARD_VALUE
                || ((ItemBlock) stack.getItem()).getMetadata(meta) != meta
                || expectedBlock.hasTileEntity(meta)) continue;
            Integer previous = tiers.putIfAbsent(meta, tier);
            if (previous != null && !previous.equals(tier))
                throw new IllegalArgumentException("Conflicting channel tier");
        }
        return tiers;
    }
}
