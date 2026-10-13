package dev.gtnh.factoryautomation.blueprint;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import com.gtnewhorizon.gtnhlib.util.CoordinatePacker;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.network.BlueprintNetwork;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Optional BlockRenderer6343 1.4.23 integration, resolved only when its client screen opens. */
@SideOnly(Side.CLIENT)
public final class BlueprintNei {

    private BlueprintNei() {}

    public static void addButton(Object handler) {
        try {
            Object button = method(handler.getClass(), "addButtonInRow", String.class).invoke(handler, "B");
            button.getClass()
                .getMethod("setTooltip", String.class)
                .invoke(button, StatCollector.translateToLocal("factoryautomation.blueprint.nei_copy"));
            button.getClass()
                .getMethod("setClickAction", Runnable.class)
                .invoke(button, (Runnable) () -> copy(handler));
        } catch (ReflectiveOperationException failure) {
            FactoryAutomation.LOG.error("Cannot add NEI blueprint button", failure);
        }
    }

    private static void copy(Object handler) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;
        if (!BlueprintTool.isTool(mc.thePlayer.getHeldItem())) {
            mc.thePlayer.addChatMessage(new ChatComponentTranslation("factoryautomation.blueprint.nei_hold"));
            return;
        }
        try {
            Object renderer = field(handler.getClass(), "renderer").get(null);
            if (renderer == null) return;
            World world = (World) field(renderer.getClass(), "world").get(renderer);
            Map<?, ?> blocks = (Map<?, ?>) field(world.getClass(), "blockMap").get(world);
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (Object key : blocks.keySet()) {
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
            List<BlockPos> positions = BlueprintGeometry
                .region(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ));
            List<BlueprintData.Cell> cells = new ArrayList<>();
            for (BlockPos p : positions) {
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
                    settings.setTag("config", config);
                } else if (!world.isAirBlock(p.x, p.y, p.z)) {
                    material = new ItemStack(block, 1, block.getDamageValue(world, p.x, p.y, p.z));
                    if (block instanceof gregtech.common.blocks.BlockLaser) settings.setString("adapter", "laserPlate");
                }
                cells.add(
                    new BlueprintData.Cell(
                        new BlockPos(p.x, p.y - 64, p.z),
                        Block.blockRegistry.getNameForObject(block),
                        world.getBlockMetadata(p.x, p.y, p.z),
                        material,
                        settings));
            }
            ItemStack controller = (ItemStack) field(handler.getClass(), "stackForm").get(handler);
            BlueprintData data = new BlueprintData(controller.getDisplayName(), cells, false, 3);
            BlueprintNetwork.importPreview(data, mc.thePlayer.inventory.currentItem);
            mc.thePlayer.closeScreen();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            mc.thePlayer.addChatMessage(new ChatComponentTranslation("factoryautomation.blueprint.nei_failed"));
            FactoryAutomation.LOG.error("Cannot copy NEI projection to blueprint", failure);
        }
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }

    private static Method method(Class<?> type, String name, Class<?> parameter) throws NoSuchMethodException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Method method = current.getDeclaredMethod(name, parameter);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {}
        }
        throw new NoSuchMethodException(name);
    }
}
