package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import org.apache.commons.lang3.tuple.Pair;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.HeatingCoilLevel;
import gregtech.api.interfaces.IHeatingCoil;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTETieredMachineBlock;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.CasingTier;
import gregtech.api.util.GlassTier;
import gregtech.common.blocks.BlockCasings5;
import gregtech.common.blocks.ItemMachines;

/** Version-specific adapters for GT 5.09.54.183. Reads prototypes; never constructs/registers machines. */
public final class GregTechUpgradeDetector {

    private final UpgradeIndex index;
    private final UpgradeIndex glassAlternatives;
    private final Map<String, ItemStack> targets;
    private final Map<String, DetectionResult> unsupportedMachines;

    private GregTechUpgradeDetector(UpgradeIndex index, UpgradeIndex glassAlternatives, Map<String, ItemStack> targets,
        Map<String, DetectionResult> unsupportedMachines) {
        this.index = index;
        this.glassAlternatives = glassAlternatives;
        this.targets = targets;
        this.unsupportedMachines = unsupportedMachines;
    }

    public static GregTechUpgradeDetector create() {
        List<UpgradeEntry> entries = new ArrayList<>();
        List<UpgradeEntry> glasses = new ArrayList<>();
        Map<String, ItemStack> targets = new HashMap<>();
        Map<String, DetectionResult> unsupported = new HashMap<>();

        Block coilBlock = GregTechAPI.sBlockCasings5;
        if (coilBlock instanceof BlockCasings5 && coilBlock instanceof IHeatingCoil) {
            for (HeatingCoilLevel level : HeatingCoilLevel.values()) {
                int meta = BlockCasings5.getMetaFromCoilHeat(level);
                // The reverse API falls back to meta 0 for None/ULV. Require a valid round trip.
                if (((IHeatingCoil) coilBlock).getCoilHeat(meta) != level) continue;
                addBlock(entries, targets, coilBlock, meta, "coil:gregtech", level.getTier(), level.getHeat() + " K");
            }
        }

        for (Pair<Block, Integer> casing : CasingTier.getCasingList()) {
            Integer tier = CasingTier.getCasingBlockTier(casing.getLeft(), casing.getRight());
            if (tier != null) {
                addBlock(
                    entries,
                    targets,
                    casing.getLeft(),
                    casing.getRight(),
                    "casing:gregtech",
                    tier,
                    voltageName(tier - 1));
            }
        }

        // In this exact API the first getMaxTierIndex() entries are the declared primary borosilicate series.
        // Other glasses only share a structural grade; that does not prove the same functional family.
        List<Pair<Block, Integer>> glassList = GlassTier.getGlassList();
        for (int i = 0; i < glassList.size(); i++) {
            Pair<Block, Integer> glass = glassList.get(i);
            if (glass == null) continue;
            Integer tier = GlassTier.getGlassBlockTier(glass.getLeft(), glass.getRight());
            if (tier == null) continue;
            addBlock(glasses, targets, glass.getLeft(), glass.getRight(), "glass:grade", tier, voltageName(tier));
            if (i < GlassTier.getMaxTierIndex()) {
                addBlock(entries, targets, glass.getLeft(), glass.getRight(), "glass:primary", tier, voltageName(tier));
            }
        }

        for (int id = 0; id < GregTechAPI.METATILEENTITIES.length; id++) {
            IMetaTileEntity machine = GregTechAPI.METATILEENTITIES[id];
            if (machine == null) continue;
            String key = machineKey(id);
            ItemStack item = machine.getStackForm(1L);
            if (item != null && item.getItem() != null) targets.put(key, item.copy());
            if (!(machine instanceof MTETieredMachineBlock)) {
                unsupported
                    .put(key, DetectionResult.unsupported(DetectionResult.Status.UNKNOWN_FAMILY, "machine_no_tier"));
                continue;
            }
            int tier = ((MTETieredMachineBlock) machine).mTier;
            String recipeName = "";
            if (machine instanceof MTEBasicMachine) {
                RecipeMap<?> recipe = ((MTEBasicMachine) machine).getRecipeMap();
                if (recipe != null) recipeName = recipe.unlocalizedName;
            }
            Optional<String> family = MachineFamily.identify(
                machine.getClass()
                    .getName(),
                machine.getMetaName(),
                tier,
                recipeName);
            if (!family.isPresent() || item == null || item.getItem() == null) {
                unsupported.put(
                    key,
                    new DetectionResult(
                        DetectionResult.Status.UNKNOWN_FAMILY,
                        new UpgradeEntry(key, "unverified:" + machine.getMetaName(), tier, voltageName(tier)),
                        Collections.emptyList(),
                        "machine_family"));
                continue;
            }
            entries.add(new UpgradeEntry(key, family.get(), tier, voltageName(tier)));
            targets.put(key, item.copy());
        }
        return new GregTechUpgradeDetector(new UpgradeIndex(entries), new UpgradeIndex(glasses), targets, unsupported);
    }

    private static void addBlock(List<UpgradeEntry> entries, Map<String, ItemStack> targets, Block block, int meta,
        String family, int tier, String grade) {
        if (block == null || Item.getItemFromBlock(block) == null) return;
        String key = blockKey(block, meta);
        entries.add(new UpgradeEntry(key, family, tier, grade));
        targets.put(key, new ItemStack(block, 1, meta));
    }

    public DetectionResult detect(World world, int x, int y, int z) {
        return detect(world, x, y, z, UpgradeDirection.UPGRADE);
    }

    public DetectionResult detect(World world, int x, int y, int z, UpgradeDirection direction) {
        // blockExists does not load a missing chunk. Do this before getBlock/getTileEntity.
        if (!world.blockExists(x, y, z)) {
            return DetectionResult.unsupported(DetectionResult.Status.UNLOADED, "unloaded");
        }
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof IGregTechTileEntity) {
            IGregTechTileEntity gt = (IGregTechTileEntity) tile;
            if (gt.getMetaTileEntity() == null) {
                return DetectionResult.unsupported(DetectionResult.Status.UNSUPPORTED, "missing_machine");
            }
            return detectMachine(gt.getMetaTileID(), direction);
        }
        return detectBlock(world.getBlock(x, y, z), world.getBlockMetadata(x, y, z), direction);
    }

    public DetectionResult detect(ItemStack stack) {
        return detect(stack, UpgradeDirection.UPGRADE);
    }

    public DetectionResult detect(ItemStack stack, UpgradeDirection direction) {
        if (stack == null || stack.getItem() == null) {
            return DetectionResult.unsupported(DetectionResult.Status.UNSUPPORTED, "empty_hand");
        }
        if (stack.getItem() instanceof ItemMachines) return detectMachine(stack.getItemDamage(), direction);
        return detectBlock(Block.getBlockFromItem(stack.getItem()), stack.getItemDamage(), direction);
    }

    private DetectionResult detectMachine(int id, UpgradeDirection direction) {
        String key = machineKey(id);
        if (index.contains(key)) return index.detect(key, direction);
        DetectionResult result = unsupportedMachines.get(key);
        return result == null ? DetectionResult.unsupported(DetectionResult.Status.UNSUPPORTED, "missing_machine")
            : result;
    }

    private DetectionResult detectBlock(Block block, int meta, UpgradeDirection direction) {
        // Normalize GT's active coil display metadata through its verified reverse mapping.
        if (block == GregTechAPI.sBlockCasings5 && block instanceof IHeatingCoil) {
            HeatingCoilLevel heat = ((IHeatingCoil) block).getCoilHeat(meta);
            int normalized = BlockCasings5.getMetaFromCoilHeat(heat);
            if (((IHeatingCoil) block).getCoilHeat(normalized) != heat) {
                return DetectionResult.unsupported(DetectionResult.Status.UNSUPPORTED, "not_indexed");
            }
            meta = normalized;
        }
        String key = blockKey(block, meta);
        if (index.contains(key)) return index.detect(key, direction);
        if (glassAlternatives.contains(key)) return glassAlternatives.detect(key, direction)
            .requireFamilyChoice();
        if (block instanceof IHeatingCoil) {
            return DetectionResult.unsupported(DetectionResult.Status.UNKNOWN_FAMILY, "coil_family");
        }
        return DetectionResult.unsupported(DetectionResult.Status.UNSUPPORTED, "not_indexed");
    }

    public ItemStack getTargetItem(UpgradeEntry entry) {
        ItemStack target = targets.get(entry.getKey());
        return target == null ? null : target.copy();
    }

    public int variantCount() {
        return index.size();
    }

    public int familyCount() {
        return index.familyCount();
    }

    public int alternativeGlassCount() {
        return glassAlternatives.size();
    }

    private static String blockKey(Block block, int meta) {
        return "block:" + Block.blockRegistry.getNameForObject(block) + "@" + meta;
    }

    private static String machineKey(int id) {
        return "mte:" + id;
    }

    private static String voltageName(int tier) {
        return tier >= 0 && tier < GTValues.VN.length ? GTValues.VN[tier] : Integer.toString(tier);
    }
}
