package dev.gtnh.factoryautomation.blueprint;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** Portable descriptions only: material stacks describe requirements and never contain paid resources. */
public final class BlueprintData {

    public static final int MAX_BYTES = 512 * 1024;
    public static final int MAX_EXPANDED_BYTES = 2 * 1024 * 1024;
    public final String id;
    public final String name;
    public final List<Cell> cells;
    public final boolean machineCapture;
    public final int frontFacing;
    public final BlockPos horizontalCenterTwice;

    public BlueprintData(String name, List<Cell> cells) {
        this(name, cells, false);
    }

    public BlueprintData(String name, List<Cell> cells, boolean machineCapture) {
        this(name, cells, machineCapture, inferFrontFacing(cells));
    }

    public BlueprintData(String name, List<Cell> cells, boolean machineCapture, int frontFacing) {
        this(
            UUID.randomUUID()
                .toString(),
            name,
            cells,
            machineCapture,
            frontFacing);
    }

    private BlueprintData(String id, String name, List<Cell> cells, boolean machineCapture, int frontFacing) {
        if (cells.isEmpty() || cells.size() > BlueprintGeometry.MAX_CELLS)
            throw new IllegalArgumentException("factoryautomation.blueprint.too_large");
        Set<BlockPos> occupied = new HashSet<>();
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (Cell cell : cells) {
            if (!occupied.add(cell.relative)
                || !cell.relative.within(new BlockPos(0, 0, 0), BlueprintGeometry.MAX_EDGE))
                throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
            minX = Math.min(minX, cell.relative.x);
            maxX = Math.max(maxX, cell.relative.x);
            minZ = Math.min(minZ, cell.relative.z);
            maxZ = Math.max(maxZ, cell.relative.z);
        }
        this.id = id;
        this.name = name;
        this.machineCapture = machineCapture;
        if (frontFacing < 0 || frontFacing > 6)
            throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
        this.frontFacing = frontFacing;
        this.cells = Collections.unmodifiableList(new ArrayList<>(cells));
        horizontalCenterTwice = new BlockPos(minX + maxX, 0, minZ + maxZ);
    }

    public BlockPos rotatedPosition(BlockPos relative, int turns) {
        return BlueprintGeometry.rotate(relative, horizontalCenterTwice, turns);
    }

    public BlockPos place(BlockPos relative, BlockPos origin, int turns) {
        return BlueprintGeometry.place(relative, origin, turns, horizontalCenterTwice);
    }

    public byte[] encode() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 1);
        tag.setString("id", id);
        tag.setString("name", name);
        tag.setBoolean("machineCapture", machineCapture);
        tag.setInteger("frontFacing", frontFacing);
        NBTTagList list = new NBTTagList();
        for (Cell cell : cells) list.appendTag(cell.write());
        tag.setTag("cells", list);
        try {
            byte[] bytes = CompressedStreamTools.compress(tag);
            if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("factoryautomation.blueprint.too_large");
            // Apply the expanded-size limit at capture too, not only when loading a saved item.
            CompressedStreamTools.func_152457_a(bytes, new NBTSizeTracker(MAX_EXPANDED_BYTES));
            return bytes;
        } catch (IOException exception) {
            throw new IllegalArgumentException("factoryautomation.blueprint.invalid", exception);
        }
    }

    public static BlueprintData decode(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > MAX_BYTES)
            throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
        try {
            NBTTagCompound tag = CompressedStreamTools.func_152457_a(bytes, new NBTSizeTracker(MAX_EXPANDED_BYTES));
            if (tag.getInteger("version") != 1 || tag.getString("id")
                .length() > 40
                || tag.getString("name")
                    .length() > 128)
                throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
            NBTTagList list = tag.getTagList("cells", 10);
            List<Cell> cells = new ArrayList<>();
            if (list.tagCount() > BlueprintGeometry.MAX_CELLS)
                throw new IllegalArgumentException("factoryautomation.blueprint.too_large");
            for (int i = 0; i < list.tagCount(); i++) cells.add(Cell.read(list.getCompoundTagAt(i)));
            return new BlueprintData(
                tag.getString("id"),
                tag.getString("name"),
                cells,
                tag.getBoolean("machineCapture"),
                tag.hasKey("frontFacing", 3) ? tag.getInteger("frontFacing") : inferFrontFacing(cells));
        } catch (IOException exception) {
            throw new IllegalArgumentException("factoryautomation.blueprint.invalid", exception);
        }
    }

    private static int inferFrontFacing(List<Cell> cells) {
        // Existing 0.8.0 items have no reference-facing field. Recover it without GT prototype lookups.
        for (Cell cell : cells) if (cell.relative.equals(new BlockPos(0, 0, 0))) {
            int facing = configuredFacing(cell);
            if (facing >= 0) return facing;
        }
        for (Cell cell : cells) {
            NBTTagCompound config = cell.settings.getCompoundTag("config");
            if (config.hasKey("eRotation") || config.hasKey("eFlip")) {
                int facing = configuredFacing(cell);
                if (facing >= 0) return facing;
            }
        }
        return 2;
    }

    private static int configuredFacing(Cell cell) {
        NBTTagCompound config = cell.settings.getCompoundTag("config");
        if (config.hasKey("mMainFacing")) return config.getByte("mMainFacing");
        if (config.hasKey("mFacing")) return config.getByte("mFacing");
        if (cell.settings.hasKey("forward")) return cell.settings.getInteger("forward");
        return -1;
    }

    public static final class Cell {

        public final BlockPos relative;
        public final String block;
        public final int meta;
        public final ItemStack material;
        public final NBTTagCompound settings;

        public Cell(BlockPos relative, String block, int meta, ItemStack material, NBTTagCompound settings) {
            if (block.isEmpty() || block.length() > 256 || meta < 0 || meta > 65535)
                throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
            this.relative = relative;
            this.block = block;
            this.meta = meta;
            this.material = ItemStack.copyItemStack(material);
            this.settings = (NBTTagCompound) settings.copy();
        }

        public boolean air() {
            return "minecraft:air".equals(block);
        }

        public NBTTagCompound write() {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setIntArray("position", new int[] { relative.x, relative.y, relative.z });
            tag.setString("block", block);
            tag.setInteger("meta", meta);
            if (material != null) tag.setTag("material", material.writeToNBT(new NBTTagCompound()));
            tag.setTag("settings", settings.copy());
            return tag;
        }

        public static Cell read(NBTTagCompound tag) {
            int[] position = tag.getIntArray("position");
            if (position.length != 3) throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
            ItemStack material = tag.hasKey("material") ? ItemStack.loadItemStackFromNBT(tag.getCompoundTag("material"))
                : null;
            if (!"minecraft:air".equals(tag.getString("block")) && material == null)
                throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
            return new Cell(
                new BlockPos(position[0], position[1], position[2]),
                tag.getString("block"),
                tag.getInteger("meta"),
                material,
                tag.getCompoundTag("settings"));
        }
    }
}
