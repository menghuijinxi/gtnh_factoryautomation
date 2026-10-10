package dev.gtnh.factoryautomation.ae.wireless;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.parts.IPart;
import appeng.parts.BusCollisionHelper;

/** Native part boxes are the single source of geometry for selection, collision and block bounds. */
public final class WirelessBusGeometry {

    private WirelessBusGeometry() {}

    public static List<AxisAlignedBB> boxes(IPart part, ForgeDirection side, Entity entity, boolean visual) {
        List<AxisAlignedBB> boxes = new ArrayList<>();
        if (part != null) part.getBoxes(new BusCollisionHelper(boxes, side, entity, visual));
        return boxes;
    }

    public static AxisAlignedBB bounds(List<AxisAlignedBB> boxes) {
        AxisAlignedBB bounds = null;
        for (AxisAlignedBB box : boxes) bounds = bounds == null ? box.copy() : bounds.func_111270_a(box);
        return bounds == null ? AxisAlignedBB.getBoundingBox(0.5, 0.5, 0.5, 0.5, 0.5, 0.5) : bounds;
    }

    public static MovingObjectPosition trace(List<AxisAlignedBB> boxes, int x, int y, int z, Vec3 from, Vec3 to) {
        Vec3 localFrom = from.addVector(-x, -y, -z);
        Vec3 localTo = to.addVector(-x, -y, -z);
        MovingObjectPosition closest = null;
        double distance = Double.MAX_VALUE;
        for (AxisAlignedBB box : boxes) {
            MovingObjectPosition hit = box.calculateIntercept(localFrom, localTo);
            if (hit != null && localFrom.squareDistanceTo(hit.hitVec) < distance) {
                distance = localFrom.squareDistanceTo(hit.hitVec);
                closest = new MovingObjectPosition(x, y, z, hit.sideHit, hit.hitVec.addVector(x, y, z));
            }
        }
        return closest;
    }
}
