package dev.gtnh.factoryautomation.blueprint;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Preserve the rejected object separately from translated text and from machine configuration NBT. */
public final class BlueprintFailure extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;
    private final NBTTagCompound details = new NBTTagCompound();

    private BlueprintFailure(String reason, Object... arguments) {
        super("factoryautomation.blueprint.unsupported");
        details.setString("reason", "factoryautomation.blueprint.reason." + reason);
        NBTTagList args = new NBTTagList();
        for (Object argument : arguments) args.appendTag(new NBTTagString(String.valueOf(argument)));
        details.setTag("arguments", args);
    }

    private BlueprintFailure(RuntimeException failure, String stage) {
        super(failure.getMessage(), failure);
        String[] parts = String.valueOf(failure.getMessage())
            .split("\\|", 2);
        String message = parts[0];
        details.setString(
            "reason",
            message.startsWith("factoryautomation.blueprint.") ? message : "factoryautomation.blueprint.placement");
        details.setString("stage", "factoryautomation.blueprint.stage." + stage);
        if (parts.length == 2) details.setString("position", parts[1]);
    }

    static BlueprintFailure building(RuntimeException failure, String stage, World world, BlueprintPlan.Change change) {
        BlueprintFailure result = failure instanceof BlueprintFailure rejected ? rejected
            : new BlueprintFailure(failure, stage);
        result.details.setString("stage", "factoryautomation.blueprint.stage." + stage);
        if (change != null) {
            result.subject(
                change.target.air() ? change.old.material : change.target.material,
                world.getTileEntity(change.position.x, change.position.y, change.position.z));
            result.at(world, change.position);
        }
        return result;
    }

    public static BlueprintFailure unsupported(String reason, Object... arguments) {
        return new BlueprintFailure(reason, arguments);
    }

    static BlueprintFailure importing(RuntimeException failure, BlueprintData.Cell source) {
        BlueprintFailure result = failure instanceof BlueprintFailure rejected ? rejected
            : new BlueprintFailure(failure, "nei_import");
        result.details.setString("stage", "factoryautomation.blueprint.stage.nei_import");
        result.details.setString("position", source.relative.toString());
        result.details.setString("block", source.block);
        result.details.setInteger("meta", source.meta);
        result.details.setString("fallback", source.block + ":" + source.meta);
        try {
            result.subject(source.material, null);
        } catch (RuntimeException ignored) {
            // A broken display name must not hide the rejected variant and its original validation failure.
            result.details.removeTag("item");
        }
        return result;
    }

    static BlueprintFailure preview(RuntimeException failure, World world, BlockPos position) {
        BlueprintFailure result = failure instanceof BlueprintFailure rejected ? rejected
            : new BlueprintFailure(failure, "nei_export");
        result.details.setString("stage", "factoryautomation.blueprint.stage.nei_export");
        result.details.setString("position", position.toString());
        try {
            result.at(world, position);
        } catch (RuntimeException ignored) {
            result.details.removeTag("item");
        }
        return result;
    }

    public BlueprintFailure subject(ItemStack stack, Object host) {
        if (stack != null) {
            ItemStack item = stack.copy();
            item.stackSize = 1;
            // Names and exact variants suffice for diagnostics; never send a rejected object's stored contents.
            NBTTagCompound name = new NBTTagCompound();
            item.setTagCompound(null);
            if (stack.hasDisplayName()) item.setStackDisplayName(stack.getDisplayName());
            details.setTag("item", item.writeToNBT(name));
            details.setString("fallback", item.getDisplayName());
        }
        if (host != null) details.setString(
            "implementation",
            host.getClass()
                .getName());
        return this;
    }

    public BlueprintFailure at(World world, BlockPos position) {
        details.setString("position", position.toString());
        Block block = world.getBlock(position.x, position.y, position.z);
        int meta = world.getBlockMetadata(position.x, position.y, position.z);
        TileEntity tile = world.getTileEntity(position.x, position.y, position.z);
        String registry = Block.blockRegistry.getNameForObject(block);
        details.setString("block", registry == null ? block.getUnlocalizedName() : registry);
        details.setInteger("meta", meta);
        if (tile != null) details.setString(
            "tile",
            tile.getClass()
                .getName());
        if (tile instanceof IGregTechTileEntity gt && gt.getMetaTileEntity() != null) details.setString(
            "machine",
            gt.getMetaTileEntity()
                .getClass()
                .getName());
        if (!details.hasKey("item")) {
            Item item = Item.getItemFromBlock(block);
            if (item != null) subject(
                new ItemStack(
                    item,
                    1,
                    tile instanceof BaseMetaTileEntity base ? base.getMetaTileID()
                        : block.getDamageValue(world, position.x, position.y, position.z)),
                tile);
            else details.setString("fallback", block.getLocalizedName());
        }
        return this;
    }

    public NBTTagCompound details() {
        return (NBTTagCompound) details.copy();
    }
}
