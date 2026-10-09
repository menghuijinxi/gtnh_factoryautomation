package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.ItemStack;

public final class UpgradePreview {

    public final BlockPos origin;
    public final boolean connected;
    public final int chainRadius;
    public final UpgradeDirection direction;
    public final EnergyUpgradeAxis energyAxis;
    public final DetectionResult detection;
    public final ItemStack source;
    public final ItemStack target;
    public final UpgradeMaterials materials;
    public final List<BlockPos> positions;
    public final int available;
    public final UpgradeFailure failure;

    public UpgradePreview(BlockPos origin, boolean connected, int chainRadius, UpgradeDirection direction,
        DetectionResult detection, ItemStack source, UpgradeMaterials materials, List<BlockPos> positions,
        UpgradeFailure failure) {
        this(
            origin,
            connected,
            chainRadius,
            direction,
            EnergyUpgradeAxis.VOLTAGE,
            detection,
            source,
            materials,
            positions,
            failure);
    }

    public UpgradePreview(BlockPos origin, boolean connected, int chainRadius, UpgradeDirection direction,
        EnergyUpgradeAxis energyAxis, DetectionResult detection, ItemStack source, UpgradeMaterials materials,
        List<BlockPos> positions, UpgradeFailure failure) {
        this.origin = origin;
        this.connected = connected;
        this.chainRadius = chainRadius;
        this.direction = direction;
        this.energyAxis = energyAxis;
        this.detection = detection;
        this.source = source;
        this.materials = materials;
        this.target = materials == null ? null : materials.displayTarget();
        this.positions = Collections.unmodifiableList(new ArrayList<>(positions));
        this.available = materials == null ? 0 : materials.available;
        this.failure = failure;
    }

    public boolean sameSelection(UpgradePreview other) {
        return failure == UpgradeFailure.READY && other.failure == UpgradeFailure.READY
            && direction == other.direction
            && energyAxis == other.energyAxis
            && connected == other.connected
            && chainRadius == other.chainRadius
            && origin.equals(other.origin)
            && positions.equals(other.positions)
            && ItemStack.areItemStacksEqual(source, other.source)
            && materials != null
            && other.materials != null
            && materials.sameSelection(other.materials);
    }

    public boolean energyHatch() {
        return detection != null && detection.getSource() != null
            && detection.getSource()
                .getFamily()
                .startsWith(EnergyHatchFamily.PREFIX);
    }

    public String operationKey() {
        return energyHatch() ? energyAxis.operationKey(direction) : direction.translationKey();
    }

    public String completedKey() {
        return energyHatch() && energyAxis == EnergyUpgradeAxis.CONNECTION ? "factoryautomation.switch.completed"
            : direction.completedKey();
    }
}
