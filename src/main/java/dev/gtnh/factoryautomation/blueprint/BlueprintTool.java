package dev.gtnh.factoryautomation.blueprint;

import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

public final class BlueprintTool {

    private static final String KEY = "factoryBlueprint";
    private static final Map<ItemStack, CachedData> CACHE = new WeakHashMap<>();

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

    public static int rotation(ItemStack stack) {
        return Math.floorMod(tag(stack).getInteger("rotation"), 4);
    }

    public static int projectionRotation(EntityPlayer player, ItemStack stack, BlueprintData data) {
        return BlueprintGeometry.rotationTowardPlayer(data.frontFacing, player.rotationYaw, rotation(stack));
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
