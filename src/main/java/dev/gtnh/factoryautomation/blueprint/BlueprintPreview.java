package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.gtnewhorizon.gtnhlib.util.CoordinatePacker;

import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Read the same complete dummy-world layout for NEI imports and native integration validation. */
public final class BlueprintPreview {

    private BlueprintPreview() {}

    public static BlueprintData capture(World world, Iterable<?> coordinates, String name) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Object key : coordinates) {
            long coordinate = (Long) key;
            int x = CoordinatePacker.unpackX(coordinate), y = CoordinatePacker.unpackY(coordinate),
                z = CoordinatePacker.unpackZ(coordinate);
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
        }
        if (minX == Integer.MAX_VALUE) throw new IllegalArgumentException("factoryautomation.blueprint.nei_controller");
        List<BlockPos> positions = BlueprintGeometry
            .region(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ));
        List<BlueprintData.Cell> cells = new ArrayList<>();
        for (BlockPos p : positions) {
            try {
                cells.add(cell(world, p));
            } catch (RuntimeException failure) {
                throw BlueprintFailure.preview(failure, world, p);
            }
        }
        return new BlueprintData(name, cells, false, 3);
    }

    private static BlueprintData.Cell cell(World world, BlockPos p) {
        Block block = world.getBlock(p.x, p.y, p.z);
        NBTTagCompound settings = new NBTTagCompound();
        ItemStack material = null;
        TileEntity tile = world.getTileEntity(p.x, p.y, p.z);
        if (tile instanceof BaseMetaTileEntity base) {
            material = new ItemStack(GregTechAPI.sBlockMachines, 1, base.getMetaTileID());
            settings.setInteger("machine", base.getMetaTileID());
            NBTTagCompound config = new NBTTagCompound();
            config.setByte(
                "mFacing",
                (byte) base.getFrontFacing()
                    .ordinal());
            if (base.getMetaTileEntity() instanceof gtnhintergalactic.tile.multi.elevator.TileEntitySpaceElevator)
                BlueprintTecTech.captureElevator(base.getMetaTileEntity(), BlueprintState.full(base), config);
            settings.setTag("config", config);
        } else if (!world.isAirBlock(p.x, p.y, p.z)) {
            material = new ItemStack(block, 1, block.getDamageValue(world, p.x, p.y, p.z));
            if (block instanceof gregtech.common.blocks.BlockLaser) settings.setString("adapter", "laserPlate");
        }
        return new BlueprintData.Cell(
            new BlockPos(p.x, p.y - 64, p.z),
            Block.blockRegistry.getNameForObject(block),
            world.getBlockMetadata(p.x, p.y, p.z),
            material,
            settings);
    }
}
