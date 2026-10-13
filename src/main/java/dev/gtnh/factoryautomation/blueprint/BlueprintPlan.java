package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;

import com.gtnewhorizon.structurelib.structure.IItemSource;

import appeng.api.parts.IPart;
import appeng.api.parts.PartItemStack;
import appeng.tile.networking.TileCableBus;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** Read-only plan and explicit inventory reconciliation, built again before accepting confirmation. */
public final class BlueprintPlan {

    public final BlueprintData data;
    public final BlockPos origin;
    public final int rotation;
    public final BlueprintSelection selection;
    public final BlueprintOperation operation;
    public int excluded;
    public final List<Change> changes = new ArrayList<>();
    public final BlueprintBill bill = new BlueprintBill();
    public final BlueprintBill returns = new BlueprintBill();
    public int kept;
    public int removed;
    public int replaced;
    public int added;

    public BlueprintPlan(EntityPlayerMP player, BlueprintData data, BlockPos origin, int rotation) {
        this(player, data, origin, rotation, new BlueprintSelection(player.worldObj, data, origin, rotation));
    }

    public BlueprintPlan(EntityPlayerMP player, BlueprintData data, BlockPos origin, int rotation,
        BlueprintSelection selection) {
        this(player, data, origin, rotation, selection, BlueprintOperation.COPY);
    }

    public BlueprintPlan(EntityPlayerMP player, BlueprintData data, BlockPos origin, int rotation,
        BlueprintSelection selection, BlueprintOperation operation) {
        this.data = data;
        this.origin = origin;
        this.rotation = rotation;
        this.selection = selection.copy();
        this.operation = operation;
        World world = player.worldObj;
        for (BlueprintData.Cell source : data.cells) {
            // Saved air defines capture/rotation bounds, never a request to clear the destination.
            // CUT/DELETE still turn explicitly selected solid source cells into air below.
            if (source.air()) continue;
            if (!this.selection.includes(source.relative)) {
                excluded++;
                continue;
            }
            BlockPos p = data.place(source.relative, origin, rotation);
            if (!world.blockExists(p.x, p.y, p.z) || p.y < 0 || p.y >= world.getHeight())
                throw BlueprintState.error("unloaded", p);
            if (!world.canMineBlock(player, p.x, p.y, p.z)
                || !player.canPlayerEdit(p.x, p.y, p.z, 1, player.getHeldItem()))
                throw BlueprintState.error("permission", p);
            if (!removing()) BlueprintState.verifyBinding(source.settings, player);
            BlueprintData.Cell target = removing()
                ? new BlueprintData.Cell(source.relative, "minecraft:air", 0, null, new NBTTagCompound())
                : BlueprintState.rotated(source, rotation);
            if (!removing()) BlueprintInputMirror.relocate(target.settings, data, origin, rotation);
            BlueprintData.Cell old = BlueprintState.capture(world, p, p, player);
            if (removing() && !BlueprintState.same(source, old)) throw BlueprintState.error("changed", p);
            if (target.air() && old.air()) continue;
            boolean same = BlueprintState.same(target, old);
            TileEntity tile = world.getTileEntity(p.x, p.y, p.z);
            validateIdle(tile, !same, p);
            if (tile instanceof TileCableBus bus) {
                java.util.Map<Integer, NBTTagCompound> wanted = BlueprintParts.parts(target.settings);
                for (ForgeDirection side : ForgeDirection.values()) {
                    IPart part = bus.getCableBus()
                        .getPart(side);
                    NBTTagCompound desired = wanted.get(side.ordinal());
                    boolean retained = same
                        && (!BlueprintParts.isMultipart(target.settings) || desired != null && BlueprintState.matches(
                            part == null ? null : part.getItemStack(PartItemStack.Network),
                            BlueprintState.readItem(desired.getCompoundTag("material"))));
                    if (!retained && part instanceof IFluidHandler handler) verifyEmpty(handler, p);
                }
            }
            if (!same && world.getBlock(p.x, p.y, p.z)
                .getBlockHardness(world, p.x, p.y, p.z) < 0) throw BlueprintState.error("permission", p);
            Change change = new Change(p, target, old, same);
            changes.add(change);
            if (same) kept++;
            else if (target.air()) removed++;
            else if (old.air()) added++;
            else replaced++;
            account(changes.get(changes.size() - 1), bill, returns);
        }
    }

    public boolean removing() {
        return operation != BlueprintOperation.COPY;
    }

    static void account(Change change, BlueprintBill bill, BlueprintBill returns) {
        if (!change.same) {
            if (!change.old.air() && !BlueprintParts.isMultipart(change.old.settings))
                returns.add(change.old.material, 1);
            for (ItemStack item : BlueprintState.contents(change.old.settings)) returns.add(item, item.stackSize);
            bill.add(
                change.target.material,
                change.target.air() || BlueprintParts.isMultipart(change.target.settings) ? 0 : 1);
        }
        BlueprintReconciliation
            .compare(change.target.settings, change.same ? change.old.settings : new NBTTagCompound(), bill, returns);
    }

    private static void validateIdle(TileEntity tile, boolean replacing, BlockPos p) {
        if (tile == null) return;
        NBTTagCompound tag = BlueprintState.full(tile);
        if (tag.getInteger("mMaxProgresstime") > 0 || tag.getInteger("mProgresstime") > 0
            || tag.getInteger("mOutputItemsLength") > 0
            || tag.getInteger("mOutputFluidsLength") > 0) throw BlueprintState.error("busy", p);
        if (replacing) {
            for (String key : new String[] { "mFluid", "mFluidOut", "mOutputFluid" }) if (tag.getCompoundTag(key)
                .getInteger("Amount") > 0) throw BlueprintState.error("fluid", p);
            if (tag.getLong("mStoredSteam") > 0) throw BlueprintState.error("fluid", p);
            if (tile instanceof IFluidHandler handler) verifyEmpty(handler, p);
        }
    }

    private static void verifyEmpty(IFluidHandler handler, BlockPos p) {
        for (ForgeDirection side : ForgeDirection.values()) {
            FluidTankInfo[] tanks = handler.getTankInfo(side);
            if (tanks != null) for (FluidTankInfo tank : tanks)
                if (tank != null && tank.fluid != null && tank.fluid.amount > 0) throw BlueprintState.error("fluid", p);
        }
    }

    public void query(EntityPlayerMP player) {
        if (bill.entries.isEmpty()) return;
        bill.query(
            player.capabilities.isCreativeMode ? null : IItemSource.fromPlayer(player),
            player.capabilities.isCreativeMode);
    }

    public boolean equivalent(BlueprintPlan other) {
        if (!data.id.equals(other.data.id) || operation != other.operation
            || rotation != other.rotation
            || !origin.equals(other.origin)
            || changes.size() != other.changes.size()
            || !selection.equivalent(other.selection)) return false;
        for (int i = 0; i < changes.size(); i++) {
            Change first = changes.get(i);
            Change second = other.changes.get(i);
            if (!first.position.equals(second.position) || !first.old.write()
                .equals(second.old.write())) return false;
        }
        return true;
    }

    public static final class Change {

        public final BlockPos position;
        public final BlueprintData.Cell target;
        public final BlueprintData.Cell old;
        public final boolean same;

        Change(BlockPos position, BlueprintData.Cell target, BlueprintData.Cell old, boolean same) {
            this.position = position;
            this.target = target;
            this.old = old;
            this.same = same;
        }
    }
}
