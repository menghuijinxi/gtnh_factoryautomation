package dev.gtnh.factoryautomation.blueprint;

import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

public final class BlueprintTool {

    private static final String KEY = "factoryBlueprint";
    private static final Map<ItemStack, CachedData> CACHE = new WeakHashMap<>();
    private static final int GROUND_TRACE_DISTANCE = 64;
    private static final int REGION_POINT_DISTANCE = BlueprintGeometry.PREVIEW_DISTANCE;

    private BlueprintTool() {}

    public static boolean isTool(ItemStack stack) {
        return stack != null && stack.getItem() == FactoryAutomation.blueprintTool;
    }

    public static NBTTagCompound tag(ItemStack stack) {
        return stack != null && stack.hasTagCompound() ? stack.getTagCompound()
            .getCompoundTag(KEY) : new NBTTagCompound();
    }

    public static void write(ItemStack stack, NBTTagCompound data) {
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound()
            .setTag(KEY, data);
    }

    public static boolean regionMode(ItemStack stack) {
        return tag(stack).getBoolean("region");
    }

    public static boolean followsRotation(ItemStack stack) {
        NBTTagCompound tag = tag(stack);
        String key = regionMode(stack) ? "regionFollowRotation" : "machineFollowRotation";
        return tag.hasKey(key) ? tag.getBoolean(key) : !regionMode(stack);
    }

    public static void toggleRotationFollow(EntityPlayer player, ItemStack stack) {
        boolean enabled = followsRotation(stack);
        NBTTagCompound tag = tag(stack);
        String prefix = regionMode(stack) ? "region" : "machine";
        if (enabled) {
            BlueprintData data = read(stack);
            int turns = data == null ? 0 : projectionRotation(player, stack, data);
            tag.setInteger(prefix + "StaticRotation", Math.floorMod(turns - rotation(stack), 4));
        }
        tag.setBoolean(prefix + "FollowRotation", !enabled);
        write(stack, tag);
    }

    public static BlueprintOperation operation(ItemStack stack) {
        return BlueprintOperation.from(tag(stack).getInteger("operation"));
    }

    public static void cycleOperation(ItemStack stack) {
        NBTTagCompound tag = tag(stack);
        tag.setInteger(
            "operation",
            operation(stack).next()
                .ordinal());
        tag.removeTag("start");
        write(stack, tag);
    }

    public static boolean canProject(ItemStack stack) {
        return operation(stack) == BlueprintOperation.COPY;
    }

    public static void cancelSelection(ItemStack stack) {
        NBTTagCompound tag = tag(stack);
        tag.removeTag("start");
        write(stack, tag);
    }

    public static boolean focusEnabled(ItemStack stack) {
        return !tag(stack).getBoolean("disableFocus");
    }

    public static BlueprintData read(ItemStack stack) {
        byte[] data = tag(stack).getByteArray("data");
        if (data.length == 0) return null;
        synchronized (CACHE) {
            CachedData cached = CACHE.get(stack);
            if (cached != null && Arrays.equals(cached.encoded, data)) return cached.data;
            BlueprintData decoded = BlueprintData.decode(data);
            CACHE.put(stack, new CachedData(data, decoded));
            return decoded;
        }
    }

    public static void save(ItemStack stack, BlueprintData blueprint) {
        byte[] encoded = blueprint.encode();
        NBTTagCompound tag = tag(stack);
        tag.setByteArray("data", encoded);
        tag.setString("name", blueprint.name);
        tag.setInteger("count", blueprint.cells.size());
        tag.removeTag("start");
        tag.removeTag("fixed");
        write(stack, tag);
        synchronized (CACHE) {
            CACHE.put(stack, new CachedData(encoded, blueprint));
        }
    }

    public static void clear(ItemStack stack) {
        NBTTagCompound tag = tag(stack);
        tag.removeTag("data");
        tag.removeTag("name");
        tag.removeTag("count");
        tag.removeTag("start");
        tag.removeTag("fixed");
        write(stack, tag);
        synchronized (CACHE) {
            CACHE.remove(stack);
        }
    }

    public static BlockPos start(ItemStack stack, int dimension) {
        NBTTagCompound tag = tag(stack);
        int[] position = tag.getIntArray("start");
        return position.length == 3 && tag.getInteger("dimension") == dimension
            ? new BlockPos(position[0], position[1], position[2])
            : null;
    }

    public static void start(ItemStack stack, BlockPos position, int dimension) {
        NBTTagCompound tag = tag(stack);
        tag.setIntArray("start", new int[] { position.x, position.y, position.z });
        tag.setInteger("dimension", dimension);
        write(stack, tag);
    }

    public static BlockPos anchor(EntityPlayer player, ItemStack stack) {
        BlueprintData data = read(stack);
        if (data != null) return anchor(player, stack, data, projectionRotation(player, stack, data));
        NBTTagCompound tag = tag(stack);
        return BlueprintGeometry.inFront(
            player.posX,
            player.boundingBox.minY,
            player.posZ,
            player.rotationYaw,
            tag.getInteger("left"),
            tag.getInteger("up"),
            tag.getInteger("depth"));
    }

    public static BlockPos anchor(EntityPlayer player, ItemStack stack, BlueprintData data, int turns) {
        if (fixed(player, stack)) {
            NBTTagCompound tag = tag(stack);
            int[] position = tag.getIntArray("fixed");
            BlockPos offset = BlueprintGeometry.rotate(
                new BlockPos(tag.getInteger("left"), tag.getInteger("up"), tag.getInteger("depth")),
                tag.getInteger("fixedAxes"));
            return new BlockPos(position[0] + offset.x, position[1] + offset.y, position[2] + offset.z);
        }
        MovingObjectPosition hit = focusedController(player, stack, data);
        if (hit != null) {
            BlockPos relative = data.rotatedPosition(data.controller.relative, turns);
            return new BlockPos(hit.blockX - relative.x, hit.blockY - relative.y, hit.blockZ - relative.z);
        }
        NBTTagCompound tag = tag(stack);
        return BlueprintGeometry.inFront(
            player.posX,
            groundHeight(player),
            player.posZ,
            player.rotationYaw,
            data.rotatedMinimum(turns),
            data.rotatedMaximum(turns),
            tag.getInteger("left"),
            tag.getInteger("up"),
            tag.getInteger("depth"));
    }

    private static int groundHeight(EntityPlayer player) {
        MovingObjectPosition hit = trace(player);
        return hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK ? hit.blockY + 1
            : (int) Math.floor(player.boundingBox.minY);
    }

    private static MovingObjectPosition trace(EntityPlayer player) {
        return trace(player, GROUND_TRACE_DISTANCE);
    }

    private static Vec3 eyes(EntityPlayer player) {
        // Forge 1.7.10 stores a 0.12 default eye offset on the client and 1.62 on the server. Normalize
        // from the feet, retaining changes to eye height, so both sides trace the same block.
        return Vec3.createVectorHelper(
            player.posX,
            player.boundingBox.minY + 1.62F + (player.getEyeHeight() - player.getDefaultEyeHeight()),
            player.posZ);
    }

    private static MovingObjectPosition trace(EntityPlayer player, int distance) {
        Vec3 eyes = eyes(player);
        Vec3 look = player.getLook(1);
        return player.worldObj.func_147447_a(
            eyes,
            eyes.addVector(look.xCoord * distance, look.yCoord * distance, look.zCoord * distance),
            false,
            true,
            false);
    }

    /** Both capture and the live selection box use the same block or four-block air endpoint. */
    public static BlockPos regionPoint(EntityPlayer player) {
        MovingObjectPosition hit = trace(player, REGION_POINT_DISTANCE);
        if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK)
            return new BlockPos(hit.blockX, hit.blockY, hit.blockZ);
        Vec3 eyes = eyes(player), look = player.getLook(1);
        return new BlockPos(
            (int) Math.floor(eyes.xCoord + look.xCoord * REGION_POINT_DISTANCE),
            (int) Math.floor(eyes.yCoord + look.yCoord * REGION_POINT_DISTANCE),
            (int) Math.floor(eyes.zCoord + look.zCoord * REGION_POINT_DISTANCE));
    }

    public static boolean beginAirSelection(EntityPlayer player, ItemStack stack) {
        if (!isTool(stack) || !regionMode(stack)
            || tag(stack).hasKey("data")
            || start(stack, player.dimension) != null
            || player.isSneaking()) return false;
        BlockPos point = regionPoint(player);
        if (!player.worldObj.blockExists(point.x, point.y, point.z)) throw BlueprintState.error("unloaded", point);
        start(stack, point, player.dimension);
        player.addChatMessage(
            new net.minecraft.util.ChatComponentTranslation(
                "factoryautomation.blueprint.start",
                point.x,
                point.y,
                point.z));
        return true;
    }

    private static MovingObjectPosition focusedController(EntityPlayer player, ItemStack stack, BlueprintData data) {
        if (!focusEnabled(stack) || data.controller == null) return null;
        MovingObjectPosition hit = trace(player);
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || !(player.worldObj.getTileEntity(hit.blockX, hit.blockY, hit.blockZ) instanceof BaseMetaTileEntity base)
            || !(base.getMetaTileEntity() instanceof MTEMultiBlockBase)
            || base.getMetaTileID() != data.controller.settings.getInteger("machine")
            || !data.controller.block.equals(
                Block.blockRegistry.getNameForObject(player.worldObj.getBlock(hit.blockX, hit.blockY, hit.blockZ))))
            return null;
        return hit;
    }

    public static int rotation(ItemStack stack) {
        return Math.floorMod(tag(stack).getInteger("rotation"), 4);
    }

    public static int projectionRotation(EntityPlayer player, ItemStack stack, BlueprintData data) {
        if (fixed(player, stack)) return Math.floorMod(tag(stack).getInteger("fixedRotation") + rotation(stack), 4);
        if (!followsRotation(stack)) return Math.floorMod(
            tag(stack).getInteger((regionMode(stack) ? "region" : "machine") + "StaticRotation") + rotation(stack),
            4);
        MovingObjectPosition hit = focusedController(player, stack, data);
        if (hit != null) {
            BaseMetaTileEntity base = (BaseMetaTileEntity) player.worldObj
                .getTileEntity(hit.blockX, hit.blockY, hit.blockZ);
            int facing = base.getMetaTileEntity() instanceof MTEEnhancedMultiBlockBase<?>machine
                ? machine.getExtendedFacing()
                    .getDirection()
                    .ordinal()
                : base.getFrontFacing()
                    .ordinal();
            for (int turns = 0; turns < 4; turns++) if (BlueprintGeometry.facing(data.frontFacing, turns) == facing)
                return Math.floorMod(turns + rotation(stack), 4);
        }
        return BlueprintGeometry.rotationTowardPlayer(data.frontFacing, player.rotationYaw, rotation(stack));
    }

    public static boolean fixed(EntityPlayer player, ItemStack stack) {
        NBTTagCompound tag = tag(stack);
        return tag.getIntArray("fixed").length == 3 && tag.getInteger("fixedDimension") == player.dimension;
    }

    public static boolean toggleFixed(EntityPlayer player, ItemStack stack) {
        if (fixed(player, stack)) {
            NBTTagCompound tag = tag(stack);
            tag.removeTag("fixed");
            write(stack, tag);
            adjust(stack, 6);
            return false;
        }
        BlueprintData data = read(stack);
        if (data == null) return false;
        int turns = projectionRotation(player, stack, data);
        BlockPos position = anchor(player, stack, data, turns);
        adjust(stack, 6);
        NBTTagCompound tag = tag(stack);
        tag.setIntArray("fixed", new int[] { position.x, position.y, position.z });
        tag.setInteger("fixedDimension", player.dimension);
        tag.setInteger("fixedRotation", turns);
        tag.setInteger("fixedAxes", Math.floorMod((int) Math.floor(player.rotationYaw / 90 + 0.5), 4));
        write(stack, tag);
        return true;
    }

    public static void adjust(ItemStack stack, int action) {
        NBTTagCompound tag = tag(stack);
        String key = action == 0 || action == 1 ? "up" : action == 2 || action == 3 ? "left" : "depth";
        if (action >= 0 && action <= 5)
            tag.setInteger(key, Math.max(-32, Math.min(32, tag.getInteger(key) + (action % 2 == 0 ? 1 : -1))));
        else if (action == 6) {
            tag.removeTag("left");
            tag.removeTag("up");
            tag.removeTag("depth");
            tag.removeTag("rotation");
        } else if (action == 7 || action == 8)
            tag.setInteger("rotation", Math.floorMod(rotation(stack) + (action == 7 ? 1 : -1), 4));
        write(stack, tag);
    }

    private static final class CachedData {

        final byte[] encoded;
        final BlueprintData data;

        CachedData(byte[] encoded, BlueprintData data) {
            this.encoded = Arrays.copyOf(encoded, encoded.length);
            this.data = data;
        }
    }
}
