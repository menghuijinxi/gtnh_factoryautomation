package dev.gtnh.factoryautomation.upgrade;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import dev.gtnh.factoryautomation.item.ToolSettings;

/** Bounded block ray: select the Nth upgradeable block behind the normal surface, using native selection shapes. */
public final class PenetratingTarget {

    public static final int SEARCH_DISTANCE = 32;

    private PenetratingTarget() {}

    interface Access {

        boolean loaded(BlockPos position);

        MovingObjectPosition hit(BlockPos position, Vec3 start, Vec3 end);

        boolean eligible(BlockPos position);
    }

    public static double reach(double normalReach, int penetration) {
        return normalReach + (penetration > 0 ? SEARCH_DISTANCE : 0);
    }

    public static MovingObjectPosition trace(EntityPlayerMP player, GregTechUpgradeDetector detector) {
        Vec3 start = Vec3.createVectorHelper(player.posX, player.posY + player.getEyeHeight(), player.posZ);
        return trace(
            player.worldObj,
            start,
            player.getLook(1),
            player.theItemInWorldManager.getBlockReachDistance(),
            ToolSettings.read(player.getHeldItem()),
            detector);
    }

    public static MovingObjectPosition surface(EntityPlayerMP player) {
        Vec3 start = Vec3.createVectorHelper(player.posX, player.posY + player.getEyeHeight(), player.posZ);
        Vec3 look = player.getLook(1);
        double distance = player.theItemInWorldManager.getBlockReachDistance();
        return player.worldObj.rayTraceBlocks(
            start,
            start.addVector(look.xCoord * distance, look.yCoord * distance, look.zCoord * distance));
    }

    public static MovingObjectPosition trace(World world, Vec3 start, Vec3 look, double normalReach,
        ToolSettings settings, GregTechUpgradeDetector detector) {
        if (settings.penetration() == 0) return world.rayTraceBlocks(
            start,
            start.addVector(look.xCoord * normalReach, look.yCoord * normalReach, look.zCoord * normalReach));
        return trace(start, look, normalReach, settings.penetration(), new Access() {

            @Override
            public boolean loaded(BlockPos position) {
                return world.blockExists(position.x, position.y, position.z);
            }

            @Override
            public MovingObjectPosition hit(BlockPos position, Vec3 from, Vec3 to) {
                Block block = world.getBlock(position.x, position.y, position.z);
                int meta = world.getBlockMetadata(position.x, position.y, position.z);
                return block.canCollideCheck(meta, false)
                    ? block.collisionRayTrace(world, position.x, position.y, position.z, from, to)
                    : null;
            }

            @Override
            public boolean eligible(BlockPos position) {
                DetectionResult result = detector
                    .detect(world, position.x, position.y, position.z, settings.direction(), settings.energyAxis());
                for (DetectionResult grade : detector
                    .getTargetGrades(result, settings.direction(), settings.energyAxis())) {
                    if (grade.hasUsableTargets() && !detector.getTargetOptions(grade)
                        .isEmpty()) return true;
                }
                return false;
            }
        });
    }

    static MovingObjectPosition trace(Vec3 start, Vec3 look, double normalReach, int penetration, Access access) {
        if (!finite(start) || !finite(look)
            || !Double.isFinite(normalReach)
            || normalReach <= 0
            || normalReach > 256
            || penetration < 0
            || penetration > ToolSettings.MAX_PENETRATION) return null;
        double length = look.lengthVector();
        if (length < 1.0e-12) return null;
        double dx = look.xCoord / length;
        double dy = look.yCoord / length;
        double dz = look.zCoord / length;
        double distance = reach(normalReach, penetration);
        Vec3 end = start.addVector(dx * distance, dy * distance, dz * distance);
        int x = MathHelper.floor_double(start.xCoord);
        int y = MathHelper.floor_double(start.yCoord);
        int z = MathHelper.floor_double(start.zCoord);
        int stepX = Double.compare(dx, 0);
        int stepY = Double.compare(dy, 0);
        int stepZ = Double.compare(dz, 0);
        double nextX = boundary(start.xCoord, x, dx);
        double nextY = boundary(start.yCoord, y, dy);
        double nextZ = boundary(start.zCoord, z, dz);
        double deltaX = dx == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dx);
        double deltaY = dy == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dy);
        double deltaZ = dz == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dz);
        boolean surfaceFound = false;
        int layers = 0;
        // Each voxel is visited once. Air and ordinary obstructions do not spend a target layer or load chunks.
        for (int visited = 0; visited < 512; visited++) {
            BlockPos position = new BlockPos(x, y, z);
            if (!access.loaded(position)) return null;
            MovingObjectPosition hit = access.hit(position, start, end);
            if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                // Penetration extends behind a normally reachable surface, never starts at a distant block.
                if (!surfaceFound) {
                    double surfaceDistance = start.distanceTo(hit.hitVec);
                    if (surfaceDistance > normalReach + 1.0e-7) return null;
                    if (penetration == 0) return hit;
                    surfaceFound = true;
                    distance = surfaceDistance + SEARCH_DISTANCE;
                    end = start.addVector(dx * distance, dy * distance, dz * distance);
                } else if (access.eligible(position) && ++layers == penetration) {
                    return hit;
                }
            }
            double next = Math.min(nextX, Math.min(nextY, nextZ));
            if (next > distance) return null;
            if (nextX <= next) {
                x += stepX;
                nextX += deltaX;
            }
            if (nextY <= next) {
                y += stepY;
                nextY += deltaY;
            }
            if (nextZ <= next) {
                z += stepZ;
                nextZ += deltaZ;
            }
        }
        return null;
    }

    private static double boundary(double origin, int cell, double direction) {
        if (direction == 0) return Double.POSITIVE_INFINITY;
        return ((direction > 0 ? cell + 1.0 : cell) - origin) / direction;
    }

    private static boolean finite(Vec3 vector) {
        return vector != null && Double.isFinite(vector.xCoord)
            && Double.isFinite(vector.yCoord)
            && Double.isFinite(vector.zCoord);
    }
}
