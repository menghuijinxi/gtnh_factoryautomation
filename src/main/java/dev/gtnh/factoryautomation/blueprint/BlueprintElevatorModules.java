package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.gtnewhorizon.structurelib.structure.IStructureWalker;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gtnhintergalactic.tile.multi.elevator.TileEntitySpaceElevator;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleBase;

/** Rebuild native module references after placement, rollback and undo without copying connections into blueprints. */
final class BlueprintElevatorModules {

    private BlueprintElevatorModules() {}

    static void verify(TileEntitySpaceElevator elevator) {
        for (TileEntityModuleBase module : elevator.mProjectModuleHatches) {
            var base = module.getBaseMetaTileEntity();
            if (!module.checkStructure(true, base))
                throw BlueprintState.error("unformed", new BlockPos(base.getXCoord(), base.getYCoord(), base.getZCoord()));
        }
    }

    static void refresh(World world, Collection<BlockPos> changed) {
        if (changed.isEmpty() || world.loadedTileEntityList == null) return;
        // Inspect loaded controllers only; neither this discovery nor the native walker may load new chunks.
        Set<Object> candidates = new HashSet<>(world.loadedTileEntityList);
        // Freshly placed controllers may still be queued for insertion into loadedTileEntityList this tick.
        for (BlockPos p : changed) if (world.blockExists(p.x, p.y, p.z))
            candidates.add(world.getTileEntity(p.x, p.y, p.z));
        for (Object candidate : candidates) {
            if (!(candidate instanceof BaseMetaTileEntity base)
                || !(base.getMetaTileEntity() instanceof TileEntitySpaceElevator elevator)) continue;
            Set<BlockPos> nearby = new HashSet<>();
            BlockPos origin = new BlockPos(base.xCoord, base.yCoord, base.zCoord);
            for (BlockPos position : changed) if (position.within(origin, 64)) nearby.add(position);
            if (nearby.isEmpty() || !world.blockExists(base.xCoord, base.yCoord, base.zCoord)
                || world.getTileEntity(base.xCoord, base.yCoord, base.zCoord) != base) continue;
            try {
                if (!intersects(elevator, nearby)) continue;
                // Reading GT NBT replaces MetaTileEntity instances even when a block itself is retained.
                for (TileEntityModuleBase module : elevator.mProjectModuleHatches) module.disconnect();
                elevator.mProjectModuleHatches.clear();
                // Native server ticks reconnect eligible modules and supply power; a stopped host stays stopped.
                if (!elevator.checkStructure(true, base)) {
                    for (TileEntityModuleBase module : elevator.mProjectModuleHatches) module.disconnect();
                    elevator.mProjectModuleHatches.clear();
                }
                base.markDirty();
            } catch (RuntimeException failure) {
                FactoryAutomation.LOG.error("Blueprint space elevator refresh failed at {}", origin, failure);
            }
        }
    }

    private static boolean intersects(TileEntitySpaceElevator elevator, Set<BlockPos> changed) {
        boolean[] found = { false };
        IStructureWalker walker = IStructureWalker.ignoreBlockUnloaded((element, world, x, y, z, a, b, c) -> {
            if (changed.contains(new BlockPos(x, y, z))) found[0] = true;
            return true;
        });
        TileEntity base = (TileEntity) elevator.getBaseMetaTileEntity();
        // Offsets match the pinned GT 5.09.54.183 structure definitions. Walk both possible host pieces so a
        // newly installed module also triggers discovery when the previous structure had no module there.
        elevator.getStructureDefinition()
            .iterate(
                "main",
                base.getWorldObj(),
                elevator.getExtendedFacing(),
                base.xCoord,
                base.yCoord,
                base.zCoord,
                17,
                39,
                14,
                walker);
        if (!found[0]) elevator.getStructureDefinition()
            .iterate(
                "extended",
                base.getWorldObj(),
                elevator.getExtendedFacing(),
                base.xCoord,
                base.yCoord,
                base.zCoord,
                23,
                1,
                20,
                walker);
        return found[0];
    }
}
