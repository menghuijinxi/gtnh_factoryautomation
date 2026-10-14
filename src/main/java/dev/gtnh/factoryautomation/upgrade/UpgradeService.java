package dev.gtnh.factoryautomation.upgrade;

import java.util.Collections;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

import com.gtnewhorizon.structurelib.structure.IItemSource;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.item.ToolSettings;

public final class UpgradeService {

    public static final int MAX_BLOCKS = 16384;
    public static final int MAX_RADIUS = 256;
    private final GregTechUpgradeDetector detector;

    public UpgradeService(GregTechUpgradeDetector detector) {
        this.detector = detector;
    }

    public MovingObjectPosition target(EntityPlayerMP player) {
        return PenetratingTarget.trace(player, detector);
    }

    public UpgradePreview preview(EntityPlayerMP player, BlockPos origin, boolean connected) {
        return preview(player, origin, connected, UpgradeDirection.UPGRADE);
    }

    public UpgradePreview preview(EntityPlayerMP player, BlockPos origin, boolean connected,
        UpgradeDirection direction) {
        return preview(
            player,
            origin,
            connected,
            direction,
            ToolSettings.read(player.getHeldItem())
                .chainRadius());
    }

    public UpgradePreview preview(EntityPlayerMP player, BlockPos origin, boolean connected, UpgradeDirection direction,
        int chainRadius) {
        World world = player.worldObj;
        EnergyUpgradeAxis energyAxis = ToolSettings.read(player.getHeldItem())
            .energyAxis();
        DetectionResult detection = detector.detect(world, origin.x, origin.y, origin.z, direction, energyAxis);
        ItemStack source = detection.getSource() == null ? null : detector.getTargetItem(detection.getSource());
        List<DetectionResult> grades = detector.getTargetGrades(detection, direction, energyAxis);
        // Establish a display target before scanning; stock selection needs the complete group size.
        UpgradeTargetSelection selection = UpgradeTargetSelection
            .preview(grades, detector::getTargetOptions, 0, true, () -> null);
        if (selection != null) detection = selection.detection;
        UpgradeMaterials materials = selection == null
            ? UpgradeMaterials.fromStock(detector.getTargetOptions(detection), Collections.emptyMap(), 0)
            : selection.materials;
        List<BlockPos> positions = Collections.emptyList();
        UpgradeFailure failure = detectionFailure(detection);
        if (failure == UpgradeFailure.READY && (source == null || selection == null))
            failure = UpgradeFailure.UNSUPPORTED;
        if (failure == UpgradeFailure.READY) {
            try {
                positions = WorldUpgradeSelection.scan(
                    world,
                    detector,
                    origin,
                    detection.getSource()
                        .getKey(),
                    connected,
                    chainRadius);
                selection = UpgradeTargetSelection.preview(
                    grades,
                    detector::getTargetOptions,
                    positions.size(),
                    player.capabilities.isCreativeMode,
                    () -> IItemSource.fromPlayer(player));
                detection = selection.detection;
                materials = selection.materials;
                for (int i = 0; i < positions.size(); i++) {
                    WorldUpgradeOperations.inspect(player, positions.get(i), materials.replacement(i));
                }
            } catch (UpgradeException e) {
                failure = e.failure;
            } catch (RuntimeException e) {
                FactoryAutomation.LOG.error("Could not prepare upgrade preview at {}", origin, e);
                failure = UpgradeFailure.MATERIAL_ERROR;
            }
        }
        return new UpgradePreview(
            origin,
            connected,
            chainRadius,
            direction,
            energyAxis,
            detection,
            source,
            materials,
            positions,
            failure);
    }

    public UpgradeFailure confirm(EntityPlayerMP player, UpgradePreview original) {
        if (original == null || original.failure != UpgradeFailure.READY) return UpgradeFailure.CHANGED;
        UpgradePreview current = preview(player, original.origin, original.connected, original.direction);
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

    static UpgradeFailure detectionFailure(DetectionResult detection) {
        switch (detection.getStatus()) {
            case UNIQUE:
            case EQUIVALENT:
                return UpgradeFailure.READY;
            case AMBIGUOUS:
                return UpgradeFailure.AMBIGUOUS;
            case NO_HIGHER_REGISTERED:
                return UpgradeFailure.NO_HIGHER;
            case NO_LOWER_REGISTERED:
                return UpgradeFailure.NO_LOWER;
            case NO_CONNECTION_REGISTERED:
                return UpgradeFailure.NO_CONNECTION;
            case UNKNOWN_FAMILY:
                return UpgradeFailure.UNKNOWN_FAMILY;
            case UNLOADED:
                return UpgradeFailure.UNLOADED;
            default:
                return UpgradeFailure.UNSUPPORTED;
        }
    }
}
