package dev.gtnh.factoryautomation.upgrade;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.util.ItemStackPredicate;
import com.gtnewhorizon.structurelib.util.ItemStackPredicate.NBTMode;

import dev.gtnh.factoryautomation.FactoryAutomation;

public final class UpgradeService {

    public static final int MAX_BLOCKS = 512;
    public static final int MAX_RADIUS = 32;
    private final GregTechUpgradeDetector detector;

    public UpgradeService(GregTechUpgradeDetector detector) {
        this.detector = detector;
    }

    public UpgradePreview preview(EntityPlayerMP player, BlockPos origin, boolean connected) {
        World world = player.worldObj;
        DetectionResult detection = detector.detect(world, origin.x, origin.y, origin.z);
        ItemStack source = detection.getSource() == null ? null : detector.getTargetItem(detection.getSource());
        ItemStack target = detection.getCandidates()
            .size() == 1 ? detector.getTargetItem(
                detection.getCandidates()
                    .get(0))
                : null;
        List<BlockPos> positions = Collections.emptyList();
        int available = 0;
        UpgradeFailure failure = detectionFailure(detection);
        if (failure == UpgradeFailure.READY && (source == null || target == null)) failure = UpgradeFailure.UNSUPPORTED;
        if (failure == UpgradeFailure.READY) {
            try {
                String key = detection.getSource()
                    .getKey();
                positions = connected ? ConnectedScan.scan(origin, new ConnectedScan.Access() {

                    @Override
                    public boolean loaded(BlockPos p) {
                        // Outside world height/border is a known boundary, not an unloaded chunk.
                        return !validPosition(p) || world.blockExists(p.x, p.y, p.z);
                    }

                    @Override
                    public boolean matches(BlockPos p) {
                        return validPosition(p) && matchesSource(world, p, key);
                    }
                }, MAX_BLOCKS, MAX_RADIUS) : Collections.singletonList(origin);
                for (BlockPos p : positions) WorldUpgradeOperations.inspect(player, p, target);
                // Creative must bypass the material provider entirely, including simulation.
                if (!player.capabilities.isCreativeMode) {
                    available = count(
                        IItemSource.fromPlayer(player)
                            .take(materialFilter(target), true, positions.size()));
                }
            } catch (UpgradeException e) {
                failure = e.failure;
            } catch (RuntimeException e) {
                FactoryAutomation.LOG.error("Could not prepare upgrade preview at {}", origin, e);
                failure = UpgradeFailure.MATERIAL_ERROR;
            }
        }
        return new UpgradePreview(origin, connected, detection, source, target, positions, available, failure);
    }

    public UpgradeFailure confirm(EntityPlayerMP player, UpgradePreview original) {
        if (original == null || original.failure != UpgradeFailure.READY) return UpgradeFailure.CHANGED;
        UpgradePreview current = preview(player, original.origin, original.connected);
        if (current.failure != UpgradeFailure.READY) return current.failure;
        if (!original.sameSelection(current)) return UpgradeFailure.CHANGED;
        World world = player.worldObj;
        if (world.captureBlockSnapshots || world.restoringBlockSnapshots || !world.capturedBlockSnapshots.isEmpty()) {
            return UpgradeFailure.SPECIAL_STATE;
        }
        WorldUpgradeOperations operations = new WorldUpgradeOperations(player, current, detector);
        world.captureBlockSnapshots = true;
        try {
            return UpgradeTransaction.execute(current.positions, player.capabilities.isCreativeMode, operations);
        } finally {
            operations.finishNotifications();
        }
    }

    public boolean matchesSource(World world, BlockPos p, String key) {
        DetectionResult result = detector.detect(world, p.x, p.y, p.z);
        return result.getSource() != null && key.equals(
            result.getSource()
                .getKey());
    }

    public static Predicate<ItemStack> materialFilter(ItemStack target) {
        return ItemStackPredicate.from(target, NBTMode.EXACT);
    }

    public static int count(Map<ItemStack, Integer> extracted) {
        return extracted.values()
            .stream()
            .mapToInt(Integer::intValue)
            .sum();
    }

    private static boolean validPosition(BlockPos p) {
        return p.y >= 0 && p.y < 256 && p.x >= -30000000 && p.x < 30000000 && p.z >= -30000000 && p.z < 30000000;
    }

    private static UpgradeFailure detectionFailure(DetectionResult detection) {
        switch (detection.getStatus()) {
            case UNIQUE:
                return detection.skipsTier() ? UpgradeFailure.TIER_GAP : UpgradeFailure.READY;
            case AMBIGUOUS:
                return UpgradeFailure.AMBIGUOUS;
            case NO_HIGHER_REGISTERED:
                return UpgradeFailure.NO_HIGHER;
            case UNKNOWN_FAMILY:
                return UpgradeFailure.UNKNOWN_FAMILY;
            case UNLOADED:
                return UpgradeFailure.UNLOADED;
            default:
                return UpgradeFailure.UNSUPPORTED;
        }
    }
}
