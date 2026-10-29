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

import cpw.mods.fml.common.Loader;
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
import tectech.thing.metaTileEntity.hatch.MTEHatchEnergyMulti;

/** Version-specific adapters for GT 5.09.54.183. Reads prototypes; never constructs/registers machines. */
public final class GregTechUpgradeDetector {

    private final UpgradeIndex index;
    private final UpgradeIndex amperageIndex;
    private final EnergyConnectionIndex connectionIndex;
    private final EnergyVoltageIndex voltageIndex;
    private final int glassCount;
    private final Map<Integer, String> primaryGlasses;
    private final Map<String, ItemStack> targets;
    private final Map<String, DetectionResult> unsupportedMachines;

    private GregTechUpgradeDetector(UpgradeIndex index, UpgradeIndex amperageIndex,
        EnergyConnectionIndex connectionIndex, EnergyVoltageIndex voltageIndex, int glassCount,
        Map<Integer, String> primaryGlasses, Map<String, ItemStack> targets,
        Map<String, DetectionResult> unsupportedMachines) {
        this.index = index;
        this.amperageIndex = amperageIndex;
        this.connectionIndex = connectionIndex;
        this.voltageIndex = voltageIndex;
        this.glassCount = glassCount;
        this.primaryGlasses = primaryGlasses;
        this.targets = targets;
        this.unsupportedMachines = unsupportedMachines;
    }

    public static GregTechUpgradeDetector create() {
        List<UpgradeEntry> entries = new ArrayList<>();
        List<UpgradeEntry> amperageEntries = new ArrayList<>();
        List<EnergyConnectionIndex.Rating> energyRatings = new ArrayList<>();
        List<UpgradeEntry> glasses = new ArrayList<>();
        Map<Integer, String> primaryGlasses = new HashMap<>();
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

        StructureChannelUpgradeAdapter.append(entries, targets, GregTechUpgradeDetector::voltageName);
        PreciseAssemblerUpgradeAdapter.append(entries, targets);
        TFFTUpgradeAdapter.append(entries, targets);
        EssentiaCellUpgradeAdapter.append(entries, targets);
        FieldRestrictionCoilUpgradeAdapter.append(entries, targets);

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

        // GTStructureUtility.chainAllGlasses accepts the entire registry by structural voltage tier.
        // Keep its primary representatives only as the default when no material is required/available.
        List<Pair<Block, Integer>> glassList = GlassTier.getGlassList();
        for (int i = 0; i < glassList.size(); i++) {
            Pair<Block, Integer> glass = glassList.get(i);
            if (glass == null) continue;
            Integer tier = GlassTier.getGlassBlockTier(glass.getLeft(), glass.getRight());
            if (tier == null) continue;
            addBlock(glasses, targets, glass.getLeft(), glass.getRight(), "glass:grade", tier, voltageName(tier));
            if (i < GlassTier.getMaxTierIndex()) {
                primaryGlasses.put(tier, blockKey(glass.getLeft(), glass.getRight()));
            }
        }
        entries.addAll(glasses);

        if (Loader.isModLoaded("cropsnh")) {
            CropsNHUpgradeAdapter.append(entries, targets, GregTechUpgradeDetector::voltageName);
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
            Optional<EnergyHatchFamily.Kind> energyKind = EnergyHatchFamily.kind(
                machine.getClass()
                    .getName(),
                machine.getClass()
                    .getSuperclass()
                    .getName());
            if (energyKind.isPresent() && tier >= 0 && item != null && item.getItem() != null) {
                int ratedAmperes = machine instanceof MTEHatchEnergyMulti ? ((MTEHatchEnergyMulti) machine).maxAmperes
                    : (int) ((gregtech.api.metatileentity.MetaTileEntity) machine).maxAmperesIn();
                if (ratedAmperes > 0) {
                    energyRatings.add(
                        new EnergyConnectionIndex.Rating(key, energyKind.get(), tier, ratedAmperes, voltageName(tier)));
                    entries.add(
                        EnergyHatchFamily.entry(
                            key,
                            energyKind.get(),
                            tier,
                            ratedAmperes,
                            EnergyUpgradeAxis.VOLTAGE,
                            voltageName(tier)));
                    amperageEntries.add(
                        EnergyHatchFamily.entry(
                            key,
                            energyKind.get(),
                            tier,
                            ratedAmperes,
                            EnergyUpgradeAxis.AMPERAGE,
                            voltageName(tier)));
                    continue;
                }
            }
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
        return new GregTechUpgradeDetector(
            new UpgradeIndex(entries, Collections.singleton("glass:grade")),
            new UpgradeIndex(amperageEntries),
            new EnergyConnectionIndex(energyRatings),
            new EnergyVoltageIndex(energyRatings),
            new UpgradeIndex(glasses).size(),
            primaryGlasses,
            targets,
            unsupported);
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
        return detect(world, x, y, z, direction, EnergyUpgradeAxis.VOLTAGE);
    }

    public DetectionResult detect(World world, int x, int y, int z, UpgradeDirection direction,
        EnergyUpgradeAxis axis) {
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
            return detectMachine(gt.getMetaTileID(), direction, axis);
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
        if (stack.getItem() instanceof ItemMachines)
            return detectMachine(stack.getItemDamage(), direction, EnergyUpgradeAxis.VOLTAGE);
        return detectBlock(Block.getBlockFromItem(stack.getItem()), stack.getItemDamage(), direction);
    }

    private DetectionResult detectMachine(int id, UpgradeDirection direction, EnergyUpgradeAxis axis) {
        String key = machineKey(id);
        if (axis == EnergyUpgradeAxis.CONNECTION && connectionIndex.contains(key)) return connectionIndex.detect(key);
        if (axis == EnergyUpgradeAxis.AMPERAGE && amperageIndex.contains(key))
            return amperageIndex.detect(key, direction);
        if (axis == EnergyUpgradeAxis.VOLTAGE && voltageIndex.contains(key)) return voltageIndex.detect(key, direction);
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
        if (block instanceof IHeatingCoil) {
            return DetectionResult.unsupported(DetectionResult.Status.UNKNOWN_FAMILY, "coil_family");
        }
        return DetectionResult.unsupported(DetectionResult.Status.UNSUPPORTED, "not_indexed");
    }

    public ItemStack getTargetItem(UpgradeEntry entry) {
        ItemStack target = targets.get(entry.getKey());
        return target == null ? null : target.copy();
    }

    public List<ItemStack> getTargetOptions(DetectionResult result) {
        List<ItemStack> options = new ArrayList<>();
        for (UpgradeEntry candidate : result.getCandidates()) {
            ItemStack stack = getTargetItem(candidate);
            if (stack == null) continue;
            if ("glass:grade".equals(candidate.getFamily())) {
                Block block = Block.getBlockFromItem(stack.getItem());
                if (!(stack.getItem() instanceof net.minecraft.item.ItemBlock) || block == null
                    || block.hasTileEntity(
                        ((net.minecraft.item.ItemBlock) stack.getItem()).getMetadata(stack.getItemDamage()))) {
                    continue;
                }
                if (candidate.getKey()
                    .equals(primaryGlasses.get(candidate.getTier()))) {
                    options.add(0, stack);
                    continue;
                }
            }
            options.add(stack);
        }
        return options;
    }

    public List<DetectionResult> getTargetGrades(DetectionResult result, UpgradeDirection direction) {
        return getTargetGrades(result, direction, EnergyUpgradeAxis.VOLTAGE);
    }

    public List<DetectionResult> getTargetGrades(DetectionResult result, UpgradeDirection direction,
        EnergyUpgradeAxis axis) {
        if (axis == EnergyUpgradeAxis.VOLTAGE && result.getSource() != null
            && voltageIndex.contains(
                result.getSource()
                    .getKey()))
            return voltageIndex.targets(
                result.getSource()
                    .getKey(),
                direction);
        if (axis == EnergyUpgradeAxis.CONNECTION && result.getSource() != null
            && connectionIndex.contains(
                result.getSource()
                    .getKey()))
            return connectionIndex.targets(
                result.getSource()
                    .getKey());
        if (axis == EnergyUpgradeAxis.AMPERAGE && result.getSource() != null
            && amperageIndex.contains(
                result.getSource()
                    .getKey()))
            return amperageIndex.targets(
                result.getSource()
                    .getKey(),
                direction);
        return result.getSource() == null ? Collections.emptyList()
            : index.targets(
                result.getSource()
                    .getKey(),
                direction);
    }

    public int variantCount() {
        return index.size();
    }

    public boolean isEnergyHatch(DetectionResult result) {
        return result.getSource() != null && connectionIndex.contains(
            result.getSource()
                .getKey());
    }

    public int familyCount() {
        return index.familyCount();
    }

    public int alternativeGlassCount() {
        return glassCount;
    }

    private static String blockKey(Block block, int meta) {
        return TieredBlockFamily.key(Block.blockRegistry.getNameForObject(block), meta);
    }

    private static String machineKey(int id) {
        return "mte:" + id;
    }

    private static String voltageName(int tier) {
        return tier >= 0 && tier < GTValues.VN.length ? GTValues.VN[tier] : Integer.toString(tier);
    }
}
