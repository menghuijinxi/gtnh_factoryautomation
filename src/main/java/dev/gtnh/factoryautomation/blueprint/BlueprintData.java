package dev.gtnh.factoryautomation.blueprint;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    public static final int MAX_BYTES = 1024 * 1024;
    public static final int MAX_EXPANDED_BYTES = 64 * 1024 * 1024;
    public final String id;
    public final String name;
    public final List<Cell> cells;
    public final boolean machineCapture;
    public final int frontFacing;
    public final BlockPos horizontalCenterTwice;
    public final Cell controller;
    private final BlockPos centerTwice;
    private final BlockPos[] minimum = new BlockPos[BlueprintRotation.COUNT];
    private final BlockPos[] maximum = new BlockPos[BlueprintRotation.COUNT];
    private final Map<BlockPos, Cell> positions = new LinkedHashMap<>();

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
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (Cell cell : cells) {
            if (!occupied.add(cell.relative)
                || !cell.relative.within(new BlockPos(0, 0, 0), BlueprintGeometry.MAX_EDGE))
                throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
            minX = Math.min(minX, cell.relative.x);
            maxX = Math.max(maxX, cell.relative.x);
            minY = Math.min(minY, cell.relative.y);
            maxY = Math.max(maxY, cell.relative.y);
            minZ = Math.min(minZ, cell.relative.z);
            maxZ = Math.max(maxZ, cell.relative.z);
            positions.put(cell.relative, cell);
        }
        this.id = id;
        this.name = name;
        this.machineCapture = machineCapture;
        if (frontFacing < 0 || frontFacing > 6)
            throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
        this.frontFacing = frontFacing;
        this.cells = Collections.unmodifiableList(new ArrayList<>(cells));
        controller = findController(cells, machineCapture);
        horizontalCenterTwice = new BlockPos(minX + maxX, 0, minZ + maxZ);
        centerTwice = new BlockPos(minX + maxX, minY + maxY, minZ + maxZ);
        // Native frames only exchange/negate axes, so two opposite corners determine the exact bounds.
        // Cache every transform once; following the player must not rescan a large blueprint every frame.
        for (int index = 0; index < BlueprintRotation.COUNT; index++) {
            int turns = BlueprintRotation.at(index);
            BlockPos first = rotatedPosition(new BlockPos(minX, minY, minZ), turns);
            BlockPos last = rotatedPosition(new BlockPos(maxX, maxY, maxZ), turns);
            minimum[index] = new BlockPos(
                Math.min(first.x, last.x),
                Math.min(first.y, last.y),
                Math.min(first.z, last.z));
            maximum[index] = new BlockPos(
                Math.max(first.x, last.x),
                Math.max(first.y, last.y),
                Math.max(first.z, last.z));
        }
    }

    public BlockPos rotatedMinimum(int turns) {
        return minimum[BlueprintRotation.index(turns)];
    }

    public BlockPos rotatedMaximum(int turns) {
        return maximum[BlueprintRotation.index(turns)];
    }

    public BlockPos rotatedPosition(BlockPos relative, int turns) {
        return BlueprintGeometry.rotate(relative, centerTwice, turns);
    }

    public BlockPos place(BlockPos relative, BlockPos origin, int turns) {
        BlockPos p = rotatedPosition(relative, turns);
        return new BlockPos(origin.x + p.x, origin.y + p.y, origin.z + p.z);
    }

    public Cell cellAt(BlockPos relative) {
        return positions.get(relative);
    }

    private static Cell findController(List<Cell> cells, boolean machineCapture) {
        for (Cell cell : cells) if (cell.settings.getBoolean("mainController")) return cell;
        // Older whole-machine blueprints use the clicked controller as their origin. Older regions identify
        // StructureLib controllers by their saved alignment, without looking up GT prototypes during startup.
        for (Cell cell : cells) if ("gt".equals(cell.settings.getString("adapter"))
            && (machineCapture && cell.relative.equals(new BlockPos(0, 0, 0))
                || !machineCapture && cell.settings.getCompoundTag("config")
                    .hasKey("eRotation")))
            return cell;
        return null;
    }

    public byte[] encode() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 2);
        tag.setString("id", id);
        tag.setString("name", name);
        tag.setBoolean("machineCapture", machineCapture);
        tag.setInteger("frontFacing", frontFacing);
        NBTTagList palette = new NBTTagList();
        Map<NBTTagCompound, Integer> indices = new LinkedHashMap<>();
        int[] packed = new int[cells.size() * 4];
        int offset = 0;
        for (Cell cell : cells) {
            NBTTagCompound description = cell.write();
            description.removeTag("position");
            Integer index = indices.get(description);
            if (index == null) {
                index = indices.size();
                indices.put(description, index);
                palette.appendTag(description);
            }
            packed[offset++] = cell.relative.x;
            packed[offset++] = cell.relative.y;
            packed[offset++] = cell.relative.z;
            packed[offset++] = index;
        }
        tag.setTag("palette", palette);
        tag.setIntArray("positions", packed);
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
            int version = tag.getInteger("version");
            if ((version != 1 && version != 2) || tag.getString("id")
                .length() > 40
                || tag.getString("name")
                    .length() > 128)
                throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
            List<Cell> cells = new ArrayList<>();
            if (version == 1) {
                NBTTagList list = tag.getTagList("cells", 10);
                if (list.tagCount() > BlueprintGeometry.MAX_CELLS)
                    throw new IllegalArgumentException("factoryautomation.blueprint.too_large");
                for (int i = 0; i < list.tagCount(); i++) cells.add(Cell.read(list.getCompoundTagAt(i)));
            } else {
                int[] packed = tag.getIntArray("positions");
                NBTTagList palette = tag.getTagList("palette", 10);
                if (packed.length % 4 != 0 || packed.length == 0
                    || palette.tagCount() == 0
                    || palette.tagCount() > packed.length / 4)
                    throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
                if (packed.length / 4 > BlueprintGeometry.MAX_CELLS)
                    throw new IllegalArgumentException("factoryautomation.blueprint.too_large");
                for (int i = 0; i < packed.length; i += 4) {
                    int index = packed[i + 3];
                    if (index < 0 || index >= palette.tagCount())
                        throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
                    NBTTagCompound cell = (NBTTagCompound) palette.getCompoundTagAt(index)
                        .copy();
                    cell.setIntArray("position", new int[] { packed[i], packed[i + 1], packed[i + 2] });
                    cells.add(Cell.read(cell));
                }
            }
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
