package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.alignment.enumerable.Flip;
import com.gtnewhorizon.structurelib.alignment.enumerable.Rotation;

import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** Integer world transforms derived from native structure frames. Legacy 0..3 remain horizontal quarter-turns. */
public final class BlueprintRotation {

    private static final int SPATIAL_START = 16;
    private static final BlockPos[] AXES = { new BlockPos(1, 0, 0), new BlockPos(0, 1, 0), new BlockPos(0, 0, 1) };
    private static final List<int[]> MATRICES = matrices();
    public static final int COUNT = MATRICES.size();
    private static final ExtendedFacing[][] FRAMES = new ExtendedFacing[ExtendedFacing.VALUES.length][COUNT];

    private BlueprintRotation() {}

    public static int normalize(int rotation) {
        return rotation >= SPATIAL_START && rotation < SPATIAL_START + COUNT - 4 ? rotation
            : Math.floorMod(rotation, 4);
    }

    static int index(int rotation) {
        int normalized = normalize(rotation);
        return normalized < 4 ? normalized : normalized - SPATIAL_START + 4;
    }

    static int at(int index) {
        return index < 4 ? index : SPATIAL_START + index - 4;
    }

    public static BlockPos rotate(BlockPos p, int rotation) {
        int[] matrix = MATRICES.get(index(rotation));
        return new BlockPos(
            matrix[0] * p.x + matrix[1] * p.y + matrix[2] * p.z,
            matrix[3] * p.x + matrix[4] * p.y + matrix[5] * p.z,
            matrix[6] * p.x + matrix[7] * p.y + matrix[8] * p.z);
    }

    /** Apply a world horizontal turn after the saved spatial transform, including negative turns. */
    public static int turn(int rotation, int quarterTurns) {
        int yaw = Math.floorMod(quarterTurns, 4);
        rotation = normalize(rotation);
        if (rotation < 4) return Math.floorMod(rotation + yaw, 4);
        if (yaw == 0) return rotation;
        final int spatial = rotation;
        return find(matrix(p -> rotate(rotate(p, spatial), yaw)));
    }

    public static int between(ExtendedFacing source, ExtendedFacing target) {
        return find(matrix(p -> transform(p, source, target)));
    }

    public static int inverse(int rotation) {
        int[] m = MATRICES.get(index(rotation));
        return find(new int[] { m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8] });
    }

    public static ExtendedFacing alignment(NBTTagCompound config, int fallbackFacing) {
        int direction = config.hasKey("mMainFacing") ? config.getByte("mMainFacing")
            : config.hasKey("mFacing") ? config.getByte("mFacing") : fallbackFacing;
        if (direction < 0 || direction > 5) direction = 2;
        return ExtendedFacing.of(
            ForgeDirection.getOrientation(direction),
            Rotation.byIndex(config.getByte("eRotation")),
            Flip.byIndex(config.getByte("eFlip")));
    }

    /** Keep local roll/flip consistent with the same world transform used for every structure cell. */
    public static void rotateConfig(NBTTagCompound config, int rotation) {
        ExtendedFacing source = alignment(config, 2);
        for (String key : new String[] { "mFacing", "mMainFacing" })
            if (config.hasKey(key)) config.setByte(key, (byte) BlueprintGeometry.facing(config.getByte(key), rotation));
        if (!config.hasKey("eRotation") && !config.hasKey("eFlip")) return;
        ExtendedFacing target = rotated(source, rotation);
        config.setByte(
            "eRotation",
            (byte) target.getRotation()
                .getIndex());
        config.setByte(
            "eFlip",
            (byte) target.getFlip()
                .getIndex());
    }

    public static ExtendedFacing rotated(ExtendedFacing source, int rotation) {
        ExtendedFacing cached = FRAMES[source.ordinal()][index(rotation)];
        if (cached != null) return cached;
        ForgeDirection direction = ForgeDirection.getOrientation(
            BlueprintGeometry.facing(
                source.getDirection()
                    .ordinal(),
                rotation));
        // Equivalent native frames have two representations. Prefer preserving the saved flip.
        for (int pass = 0; pass < 2; pass++) for (ExtendedFacing candidate : ExtendedFacing.getAllWith(direction)) {
            if (pass == 0 && candidate.getFlip() != source.getFlip()) continue;
            boolean matches = true;
            for (BlockPos axis : AXES) {
                BlockPos world = world(axis, source);
                if (!rotate(world, rotation).equals(world(axis, candidate))) {
                    matches = false;
                    break;
                }
            }
            if (matches) {
                FRAMES[source.ordinal()][index(rotation)] = candidate;
                return candidate;
            }
        }
        throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
    }

    private static List<int[]> matrices() {
        List<int[]> result = new ArrayList<>();
        // Retain the existing IDs and signs; values 4..15 still normalize as legacy manual turns.
        result.add(new int[] { 1, 0, 0, 0, 1, 0, 0, 0, 1 });
        result.add(new int[] { 0, 0, -1, 0, 1, 0, 1, 0, 0 });
        result.add(new int[] { -1, 0, 0, 0, 1, 0, 0, 0, -1 });
        result.add(new int[] { 0, 0, 1, 0, 1, 0, -1, 0, 0 });
        for (ExtendedFacing frame : ExtendedFacing.VALUES) {
            int[] matrix = matrix(p -> transform(p, ExtendedFacing.DEFAULT, frame));
            if (result.stream()
                .noneMatch(existing -> Arrays.equals(existing, matrix))) result.add(matrix);
        }
        return result;
    }

    private static int find(int[] matrix) {
        for (int index = 0; index < MATRICES.size(); index++)
            if (Arrays.equals(MATRICES.get(index), matrix)) return at(index);
        throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
    }

    private static BlockPos transform(BlockPos p, ExtendedFacing source, ExtendedFacing target) {
        int[] local = new int[3], result = new int[3];
        source.getOffsetABC(new int[] { p.x, p.y, p.z }, local);
        target.getWorldOffset(local, result);
        return new BlockPos(result[0], result[1], result[2]);
    }

    private static BlockPos world(BlockPos p, ExtendedFacing frame) {
        int[] result = new int[3];
        frame.getWorldOffset(new int[] { p.x, p.y, p.z }, result);
        return new BlockPos(result[0], result[1], result[2]);
    }

    private static int[] matrix(java.util.function.UnaryOperator<BlockPos> transform) {
        BlockPos x = transform.apply(AXES[0]), y = transform.apply(AXES[1]), z = transform.apply(AXES[2]);
        return new int[] { x.x, y.x, z.x, x.y, y.y, z.y, x.z, y.z, z.z };
    }
}
