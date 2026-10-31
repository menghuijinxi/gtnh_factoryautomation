package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureWalker;

import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.common.tileentities.machines.multi.MTEAssemblyLine;
import gtnhintergalactic.tile.multi.elevator.TileEntitySpaceElevator;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleBase;

/** Collect only successful checked pieces. An attempted assembly-line direction is not part of the machine. */
public final class BlueprintCapture {

    private static final ThreadLocal<Trace> ACTIVE = new ThreadLocal<>();

    private BlueprintCapture() {}

    public static BlueprintData region(EntityPlayerMP player, BlockPos first, BlockPos second) {
        return capture(
            player,
            first,
            BlueprintGeometry.region(first, second),
            "factoryautomation.blueprint.region_name",
            false);
    }

    public static BlueprintData machine(EntityPlayerMP player, BlockPos origin) {
        World world = player.worldObj;
        if (!(world.getTileEntity(origin.x, origin.y, origin.z) instanceof BaseMetaTileEntity base)
            || !(base.getMetaTileEntity() instanceof MTEEnhancedMultiBlockBase<?>machine))
            throw BlueprintState.error("controller", origin);
        if (ACTIVE.get() != null) throw BlueprintState.error("capture_busy", origin);
        Set<BlockPos> positions = checkedPositions(machine, origin);
        if (machine instanceof TileEntitySpaceElevator elevator) {
            // Host 'M' elements accept hatches without checking each module's complete structure.
            for (TileEntityModuleBase module : new ArrayList<>(elevator.mProjectModuleHatches)) {
                var tile = module.getBaseMetaTileEntity();
                positions.addAll(
                    checkedPositions(module, new BlockPos(tile.getXCoord(), tile.getYCoord(), tile.getZCoord())));
                if (positions.size() > BlueprintGeometry.MAX_CELLS) throw BlueprintState.error("too_large", origin);
            }
        }
        ItemStack controller = new ItemStack(gregtech.api.GregTechAPI.sBlockMachines, 1, base.getMetaTileID());
        return capture(player, origin, new ArrayList<>(positions), controller.getDisplayName(), true);
    }

    private static Set<BlockPos> checkedPositions(MTEEnhancedMultiBlockBase<?> machine, BlockPos origin) {
        Trace trace = new Trace(machine, origin);
        ACTIVE.set(trace);
        try {
            if (!machine.checkStructure(true, machine.getBaseMetaTileEntity()))
                throw BlueprintState.error("unformed", origin);
            if (trace.pieces.isEmpty()) throw BlueprintState.error("controller", origin);
            Set<BlockPos> positions = new LinkedHashSet<>();
            positions.add(origin);
            Object finalGroup = trace.pieces.get(trace.pieces.size() - 1).group;
            for (int i = 0; i < trace.pieces.size(); i++) {
                Piece piece = trace.pieces.get(i);
                if (!(machine instanceof MTEAssemblyLine) || i == 0 || piece.group == finalGroup)
                    positions.addAll(piece.positions);
                if (positions.size() > BlueprintGeometry.MAX_CELLS) throw BlueprintState.error("too_large", origin);
            }
            return positions;
        } finally {
            ACTIVE.remove();
        }
    }

    private static BlueprintData capture(EntityPlayerMP player, BlockPos origin, List<BlockPos> positions, String name,
        boolean machineCapture) {
        if (positions.size() > BlueprintGeometry.MAX_CELLS) throw BlueprintState.error("too_large", origin);
        List<BlueprintData.Cell> cells = new ArrayList<>();
        for (BlockPos p : positions) {
            if (!player.worldObj.canMineBlock(player, p.x, p.y, p.z)) throw BlueprintState.error("permission", p);
            cells.add(BlueprintState.capture(player.worldObj, p, origin, player));
        }
        BlueprintInputMirror.captureReferences(cells, origin);
        int frontFacing = BlueprintGeometry.facingPlayer(player.rotationYaw);
        // Regions may start at a casing or contain accessories before their controller.
        BlockPos reference = origin;
        for (BlockPos p : positions) {
            if (player.worldObj.getTileEntity(p.x, p.y, p.z) instanceof BaseMetaTileEntity base
                && base.getMetaTileEntity() instanceof MTEMultiBlockBase) {
                reference = p;
                break;
            }
        }
        if (player.worldObj.getTileEntity(reference.x, reference.y, reference.z) instanceof BaseMetaTileEntity base) {
            frontFacing = base.getFrontFacing()
                .ordinal();
            for (BlueprintData.Cell cell : cells) if (cell.relative
                .equals(new BlockPos(reference.x - origin.x, reference.y - origin.y, reference.z - origin.z))) {
                    if (base.getMetaTileEntity() instanceof MTEMultiBlockBase)
                        cell.settings.setBoolean("mainController", true);
                    if (cell.settings.getCompoundTag("config")
                        .hasKey("mMainFacing"))
                        frontFacing = cell.settings.getCompoundTag("config")
                            .getByte("mMainFacing");
                    break;
                }
        }
        return new BlueprintData(name, cells, machineCapture, frontFacing);
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    public static void begin(MTEEnhancedMultiBlockBase<?> machine, String name, int horizontal, int vertical, int depth,
        Object group) {
        Trace trace = ACTIVE.get();
        if (trace == null || trace.machine != machine) return;
        Piece piece = new Piece(group);
        IStructureWalker walker = IStructureWalker.ignoreBlockUnloaded((element, world, x, y, z, a, b, c) -> {
            BlockPos p = new BlockPos(x, y, z);
            if (!p.within(trace.origin, BlueprintGeometry.MAX_EDGE)) throw BlueprintState.error("too_large", p);
            if (y < 0 || y >= world.getHeight() || !world.blockExists(x, y, z))
                throw BlueprintState.error("unloaded", p);
            piece.positions.add(p);
            if (piece.positions.size() > BlueprintGeometry.MAX_CELLS) throw BlueprintState.error("too_large", p);
            return true;
        });
        ((IStructureDefinition) machine.getStructureDefinition()).iterate(
            name,
            machine.getBaseMetaTileEntity()
                .getWorld(),
            machine.getExtendedFacing(),
            trace.origin.x,
            trace.origin.y,
            trace.origin.z,
            horizontal,
            vertical,
            depth,
            walker);
        trace.current = piece;
    }

    public static void finish(MTEEnhancedMultiBlockBase<?> machine, boolean success) {
        Trace trace = ACTIVE.get();
        if (trace == null || trace.machine != machine || trace.current == null) return;
        if (success) trace.pieces.add(trace.current);
        trace.current = null;
    }

    private static final class Trace {

        final MTEEnhancedMultiBlockBase<?> machine;
        final BlockPos origin;
        final List<Piece> pieces = new ArrayList<>();
        Piece current;

        Trace(MTEEnhancedMultiBlockBase<?> machine, BlockPos origin) {
            this.machine = machine;
            this.origin = origin;
        }
    }

    private static final class Piece {

        final Object group;
        final Set<BlockPos> positions = new LinkedHashSet<>();

        Piece(Object group) {
            this.group = group;
        }
    }
}
