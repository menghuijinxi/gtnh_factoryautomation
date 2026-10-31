package dev.gtnh.factoryautomation.blueprint;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityBeacon;

import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;

/** Explicit structure components; optional Thaumcraft classes are matched without a runtime dependency. */
final class BlueprintStructureTiles {

    private static final String TC_BLOCKS = "thaumcraft.common.blocks.";
    private static final String TC_TILES = "thaumcraft.common.tiles.";

    private BlueprintStructureTiles() {}

    private static boolean elevatorCable(Block block, int meta, TileEntity tile) {
        // The cable's Galacticraft superclass is optional on a minimal server classpath.
        return block == GregTechAPI.sSpaceElevatorCable && meta == 0
            && tile.getClass()
                .getName()
                .equals("gtnhintergalactic.tile.TileEntitySpaceElevatorCable");
    }

    private static boolean wardedGlass(Block block, int meta, TileEntity tile) {
        return meta == 2 && block.getClass()
            .getName()
            .equals(TC_BLOCKS + "BlockCosmeticOpaque")
            && tile.getClass()
                .getName()
                .equals(TC_TILES + "TileOwned");
    }

    private static boolean emptyComponent(Block block, int meta, TileEntity tile) {
        if (block == Blocks.beacon && meta == 0 && tile.getClass() == TileEntityBeacon.class) return true;
        if (!block.getClass()
            .getName()
            .equals(TC_BLOCKS + "BlockStoneDevice")) return false;
        String type = switch (meta) {
            case 1 -> "TilePedestal";
            case 2 -> "TileInfusionMatrix";
            case 10 -> "TileNodeStabilizer";
            case 11 -> "TileNodeConverter";
            default -> "";
        };
        return !type.isEmpty() && tile.getClass()
            .getName()
            .equals(TC_TILES + type);
    }

    static boolean supports(Block block, int meta, TileEntity tile) {
        return tile != null && (elevatorCable(block, meta, tile) || wardedGlass(block, meta, tile)
            || emptyComponent(block, meta, tile));
    }

    static void capture(Block block, int meta, TileEntity tile, NBTTagCompound settings, EntityPlayer player) {
        if (elevatorCable(block, meta, tile)) {
            // Height, motion and rendering are native runtime state. The host recheck initializes rendering.
            settings.setString("adapter", "elevatorCable");
        } else if (wardedGlass(block, meta, tile)) {
            NBTTagCompound state = BlueprintState.full(tile);
            verifyOwner(tile, state, player);
            settings.setString("adapter", "wardedGlass");
            // Ownership participates in plan revalidation, but a new placement keeps its native placing owner.
            settings.setString("owner", state.getString("owner"));
            NBTTagCompound config = new NBTTagCompound();
            config.setTag(
                "access",
                state.getTagList("access", 10)
                    .copy());
            settings.setTag("config", config);
        } else {
            verifyEmpty(block, meta, tile);
            settings.setString("adapter", "structureTile");
        }
    }

    static void apply(TileEntity tile, NBTTagCompound settings, EntityPlayer player) {
        Block block = tile.getBlockType();
        int meta = tile.getBlockMetadata();
        if (wardedGlass(block, meta, tile)) {
            NBTTagCompound state = BlueprintState.full(tile);
            verifyOwner(tile, state, player);
            if ("wardedGlass".equals(settings.getString("adapter"))) {
                state.setTag(
                    "access",
                    settings.getCompoundTag("config")
                        .getTagList("access", 10)
                        .copy());
                tile.readFromNBT(state);
            }
        } else if (!elevatorCable(block, meta, tile)) verifyEmpty(block, meta, tile);
    }

    static boolean restored(NBTTagCompound expected, NBTTagCompound actual) {
        if ("elevatorCable".equals(expected.getString("adapter")))
            return "elevatorCable".equals(actual.getString("adapter"));
        if (!"wardedGlass".equals(expected.getString("adapter"))) return true;
        return "wardedGlass".equals(actual.getString("adapter")) && expected.getCompoundTag("config")
            .getTagList("access", 10)
            .equals(
                actual.getCompoundTag("config")
                    .getTagList("access", 10));
    }

    private static void verifyOwner(TileEntity tile, NBTTagCompound state, EntityPlayer player) {
        if (!player.getCommandSenderName()
            .equals(state.getString("owner")))
            throw BlueprintState.error("permission", new BlockPos(tile.xCoord, tile.yCoord, tile.zCoord));
    }

    private static void verifyEmpty(Block block, int meta, TileEntity tile) {
        TileEntity fresh = block.createTileEntity(tile.getWorldObj(), meta);
        if (fresh == null || fresh.getClass() != tile.getClass() || !state(tile).equals(state(fresh)))
            throw BlueprintFailure.unsupported("tile");
    }

    private static NBTTagCompound state(TileEntity tile) {
        NBTTagCompound tag = BlueprintState.full(tile);
        for (String key : new String[] { "id", "x", "y", "z" }) tag.removeTag(key);
        return tag;
    }
}
