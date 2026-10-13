package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;

/** Session-local choices cover whole positions, including their configuration and inventory. */
public final class BlueprintSelection {

    public final List<Group> groups;
    private final Map<BlockPos, Integer> positions;
    private final Set<Integer> excluded;

    public BlueprintSelection(World world, BlueprintData data, BlockPos origin, int rotation) {
        this(world, data, origin, rotation, false);
    }

    public BlueprintSelection(World world, BlueprintData data, BlockPos origin, int rotation, boolean removal) {
        Map<String, Group> kinds = new LinkedHashMap<>();
        positions = new HashMap<>();
        excluded = new HashSet<>();
        for (BlueprintData.Cell cell : data.cells) {
            if (removal && cell.air()) continue;
            BlockPos p = data.place(cell.relative, origin, rotation);
            TileEntity old = world.blockExists(p.x, p.y, p.z) ? world.getTileEntity(p.x, p.y, p.z) : null;
            boolean peripheral = peripheral(cell)
                || old instanceof BaseMetaTileEntity base && base.getMetaTileEntity() instanceof MTEHatch;
            ItemStack item = cell.material;
            if (cell.air() && old instanceof BaseMetaTileEntity base)
                item = new ItemStack(GregTechAPI.sBlockMachines, 1, base.getMetaTileID());
            else if (cell.air() && world.blockExists(p.x, p.y, p.z)
                && Item.getItemFromBlock(world.getBlock(p.x, p.y, p.z)) != null)
                item = new ItemStack(world.getBlock(p.x, p.y, p.z), 1, world.getBlockMetadata(p.x, p.y, p.z));
            String key = cell.block + ":" + cell.meta + ":" + cell.settings.getInteger("machine") + ":" + peripheral;
            if (cell.air()) key += ":" + BlueprintState.writeItem(item);
            Group group = kinds.get(key);
            if (group == null) {
                group = new Group(kinds.size(), item, peripheral, cell.air());
                kinds.put(key, group);
            }
            group.count++;
            group.removal |= removal;
            boolean oldAir = !world.blockExists(p.x, p.y, p.z) || world.isAirBlock(p.x, p.y, p.z);
            if (cell.air()) group.removal |= !oldAir;
            else if (!oldAir) group.replacement |= !cell.block
                .equals(net.minecraft.block.Block.blockRegistry.getNameForObject(world.getBlock(p.x, p.y, p.z)))
                || cell.meta != world.getBlockMetadata(p.x, p.y, p.z)
                || old instanceof BaseMetaTileEntity base
                    && base.getMetaTileID() != cell.settings.getInteger("machine");
            positions.put(cell.relative, group.id);
        }
        groups = Collections.unmodifiableList(new ArrayList<>(kinds.values()));
    }

    private BlueprintSelection(BlueprintSelection source) {
        groups = source.groups;
        positions = source.positions;
        excluded = new HashSet<>(source.excluded);
    }

    public BlueprintSelection copy() {
        return new BlueprintSelection(this);
    }

    public boolean includes(BlockPos relative) {
        return !excluded.contains(positions.get(relative));
    }

    public int group(BlockPos relative) {
        return positions.get(relative);
    }

    public boolean selected(int group) {
        return group >= 0 && group < groups.size() && !excluded.contains(group);
    }

    public boolean set(int group, boolean selected) {
        if (group < 0 || group >= groups.size()) return false;
        if (selected) excluded.remove(group);
        else excluded.add(group);
        return true;
    }

    public void setAll(int category, boolean selected) {
        for (Group group : groups) if (category == -1 || category == 2 && group.removal
            || category == 3 && group.replacement
            || (category == 0 || category == 1) && group.peripheral == (category == 1)) set(group.id, selected);
    }

    public boolean allSelected() {
        return excluded.isEmpty();
    }

    public boolean equivalent(BlueprintSelection other) {
        return other != null && positions.equals(other.positions) && excluded.equals(other.excluded);
    }

    public static boolean peripheral(BlueprintData.Cell cell) {
        int id = cell.settings.getInteger("machine");
        return "gt".equals(cell.settings.getString("adapter")) && id >= 0
            && id < GregTechAPI.METATILEENTITIES.length
            && GregTechAPI.METATILEENTITIES[id] instanceof MTEHatch;
    }

    public static final class Group {

        public final int id;
        public final ItemStack item;
        public final boolean peripheral;
        public final boolean air;
        public int count;
        public boolean removal;
        public boolean replacement;

        private Group(int id, ItemStack item, boolean peripheral, boolean air) {
            this.id = id;
            this.item = ItemStack.copyItemStack(item);
            this.peripheral = peripheral;
            this.air = air;
        }
    }
}
