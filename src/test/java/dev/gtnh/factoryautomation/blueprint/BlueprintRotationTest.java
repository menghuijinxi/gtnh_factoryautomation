package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;

import dev.gtnh.factoryautomation.upgrade.BlockPos;

public class BlueprintRotationTest {

    @Test
    public void everyNativeSourceAndTargetFrameTransformsWorldCoordinatesExactly() {
        Set<Integer> transforms = new HashSet<>();
        BlockPos sample = new BlockPos(3, -7, 11);
        for (ExtendedFacing source : ExtendedFacing.VALUES) for (ExtendedFacing target : ExtendedFacing.VALUES) {
            int transform = BlueprintRotation.between(source, target);
            transforms.add(transform);
            int[] world = new int[3], expected = new int[3];
            source.getWorldOffset(new int[] { sample.x, sample.y, sample.z }, world);
            target.getWorldOffset(new int[] { sample.x, sample.y, sample.z }, expected);
            assertEquals(
                new BlockPos(expected[0], expected[1], expected[2]),
                BlueprintGeometry.rotate(new BlockPos(world[0], world[1], world[2]), transform));
            assertEquals(
                target.getDirection()
                    .ordinal(),
                BlueprintGeometry.facing(
                    source.getDirection()
                        .ordinal(),
                    transform));
        }
        assertEquals(48, transforms.size());
        assertEquals(48, BlueprintRotation.COUNT);
    }

    @Test
    public void nativeRollFlipAndBothFacingKeysFollowTheSameSpatialTransform() {
        for (ExtendedFacing source : ExtendedFacing.VALUES) for (ExtendedFacing target : ExtendedFacing.VALUES) {
            NBTTagCompound config = config(source);
            int transform = BlueprintRotation.between(source, target);
            BlueprintRotation.rotateConfig(config, transform);
            ExtendedFacing actual = BlueprintRotation.alignment(config, 2);
            assertEquals(
                target.getDirection()
                    .ordinal(),
                config.getByte("mFacing"));
            assertEquals(
                target.getDirection()
                    .ordinal(),
                config.getByte("mMainFacing"));
            assertEquals(0, BlueprintRotation.between(target, actual));
        }
    }

    @Test
    public void manualYawCompositionAndItsInversePreserveVerticalAlignmentAndLegacyTurns() {
        BlockPos sample = new BlockPos(3, 2, -1);
        for (int index = 0; index < BlueprintRotation.COUNT; index++) for (int yaw = -4; yaw <= 4; yaw++) {
            int transform = BlueprintRotation.at(index);
            int composed = BlueprintRotation.turn(transform, yaw);
            assertEquals(
                sample,
                BlueprintGeometry
                    .rotate(BlueprintGeometry.rotate(sample, transform), BlueprintRotation.inverse(transform)));
            assertEquals(
                BlueprintGeometry.rotate(BlueprintGeometry.rotate(sample, transform), Math.floorMod(yaw, 4)),
                BlueprintGeometry.rotate(sample, composed));
            assertEquals(transform, BlueprintRotation.turn(composed, -yaw));
        }
        for (int legacy = -8; legacy <= 8; legacy++)
            assertEquals(Math.floorMod(legacy, 4), BlueprintRotation.normalize(legacy));
    }

    @Test
    public void spatialBoundsAndControllerAnchorUseEveryAxisIncludingNegativeAndHalfBlockCenters() {
        BlueprintData data = new BlueprintData(
            "spatial",
            Arrays.asList(
                new BlueprintData.Cell(new BlockPos(-2, -5, -7), "minecraft:air", 0, null, new NBTTagCompound()),
                new BlueprintData.Cell(new BlockPos(3, 4, 5), "minecraft:air", 0, null, new NBTTagCompound())));
        BlockPos controller = new BlockPos(1, -1, 0), target = new BlockPos(-34, 2, -154);
        for (int index = 0; index < BlueprintRotation.COUNT; index++) {
            int transform = BlueprintRotation.at(index);
            BlockPos min = data.rotatedMinimum(transform), max = data.rotatedMaximum(transform);
            BlockPos offset = data.rotatedPosition(controller, transform);
            BlockPos anchor = new BlockPos(target.x - offset.x, target.y - offset.y, target.z - offset.z);
            assertEquals(target, data.place(controller, anchor, transform));
            Set<BlockPos> cells = new HashSet<>();
            for (BlockPos p : BlueprintGeometry.region(new BlockPos(-2, -5, -7), new BlockPos(3, 4, 5))) {
                BlockPos actual = data.rotatedPosition(p, transform);
                cells.add(actual);
                assertTrue(
                    actual.x >= min.x && actual.x <= max.x
                        && actual.y >= min.y
                        && actual.y <= max.y
                        && actual.z >= min.z
                        && actual.z <= max.z);
            }
            assertEquals(780, cells.size());
            assertEquals((max.x - min.x + 1) * (max.y - min.y + 1) * (max.z - min.z + 1), cells.size());
        }
    }

    private static NBTTagCompound config(ExtendedFacing facing) {
        NBTTagCompound config = new NBTTagCompound();
        config.setByte(
            "mFacing",
            (byte) facing.getDirection()
                .ordinal());
        config.setByte(
            "mMainFacing",
            (byte) facing.getDirection()
                .ordinal());
        config.setByte(
            "eRotation",
            (byte) facing.getRotation()
                .getIndex());
        config.setByte(
            "eFlip",
            (byte) facing.getFlip()
                .getIndex());
        return config;
    }
}
