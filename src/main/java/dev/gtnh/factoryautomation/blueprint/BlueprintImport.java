package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

/** NEI sends a layout, never arbitrary tile saves, inventories, owners or wireless bindings. */
public final class BlueprintImport {

    private BlueprintImport() {}

    public static BlueprintData validate(BlueprintData preview) {
        List<BlueprintData.Cell> cells = new ArrayList<>();
        Map<NBTTagCompound, BlueprintData.Cell> palette = new HashMap<>();
        for (BlueprintData.Cell source : preview.cells) {
            NBTTagCompound key = source.write();
            key.removeTag("position");
            BlueprintData.Cell template = palette.get(key);
            if (template == null) {
                try {
                    template = validateCell(source);
                } catch (RuntimeException failure) {
                    throw BlueprintFailure.importing(failure, source);
                }
                palette.put(key, template);
            }
            NBTTagCompound settings = (NBTTagCompound) template.settings.copy();
            if (settings.hasKey("mainController")) settings.setBoolean(
                "mainController",
                source.relative.equals(new dev.gtnh.factoryautomation.upgrade.BlockPos(0, 0, 0)));
            cells.add(
                new BlueprintData.Cell(source.relative, template.block, template.meta, template.material, settings));
        }
        BlueprintData data = new BlueprintData(preview.name, cells, false, preview.frontFacing);
        if (data.controller == null) throw new IllegalArgumentException("factoryautomation.blueprint.nei_controller");
        return data;
    }

    private static BlueprintData.Cell validateCell(BlueprintData.Cell source) {
        Block block = (Block) Block.blockRegistry.getObject(source.block);
        if (block == null) throw BlueprintFailure.unsupported("nei_block", source.block);
        NBTTagCompound settings = new NBTTagCompound();
        ItemStack material = source.material == null ? null
            : new ItemStack(source.material.getItem(), 1, source.material.getItemDamage());
        if (source.air()) {
            if (block != Blocks.air) throw BlueprintFailure.unsupported("nei_material");
            material = null;
        } else if (block == GregTechAPI.sBlockMachines) {
            int id = source.settings.getInteger("machine");
            if (id < 0 || id >= GregTechAPI.METATILEENTITIES.length
                || GregTechAPI.METATILEENTITIES[id] == null
                || material == null
                || material.getItem() != net.minecraft.item.Item.getItemFromBlock(block)
                || material.getItemDamage() != id) throw BlueprintFailure.unsupported("nei_machine", id);
            IMetaTileEntity prototype = GregTechAPI.METATILEENTITIES[id];
            if (source.meta != prototype.getTileEntityBaseType())
                throw BlueprintFailure.unsupported("nei_metadata", source.meta, prototype.getTileEntityBaseType());
            settings.setString("adapter", "gt");
            settings.setInteger("machine", id);
            NBTTagCompound config = new NBTTagCompound();
            int facing = source.settings.getCompoundTag("config")
                .getByte("mFacing");
            if (facing < 0 || facing > 5) throw BlueprintFailure.unsupported("nei_facing", facing);
            config.setByte("mFacing", (byte) facing);
            BlueprintTecTech.captureElevator(prototype, source.settings.getCompoundTag("config"), config);
            if (prototype instanceof MTEMultiBlockBase) {
                config.setByte("mMainFacing", (byte) facing);
                config.setByte("eRotation", (byte) 0);
                config.setByte("eFlip", (byte) 0);
                settings.setBoolean(
                    "mainController",
                    source.relative.equals(new dev.gtnh.factoryautomation.upgrade.BlockPos(0, 0, 0)));
            }
            settings.setTag("config", config);
        } else {
            if (!(material != null && material.getItem() instanceof ItemBlock item && item.field_150939_a == block))
                throw BlueprintFailure.unsupported("nei_material");
            // GT frames use extended metadata. Validate the actual item/block mapping, not vanilla's four bits.
            if (material.getItemDamage() != block.damageDropped(source.meta) && material.getItem()
                .getMetadata(material.getItemDamage()) != source.meta)
                throw BlueprintFailure.unsupported("nei_metadata", source.meta, material.getItemDamage());
            if (source.settings.getString("adapter")
                .equals("laserPlate")) {
                if (!(block instanceof gregtech.common.blocks.BlockLaser))
                    throw BlueprintFailure.unsupported("nei_material");
                settings.setString("adapter", "laserPlate");
                settings.setBoolean("realism", true);
            }
        }
        return new BlueprintData.Cell(source.relative, source.block, source.meta, material, settings);
    }
}
