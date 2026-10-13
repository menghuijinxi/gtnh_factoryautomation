package dev.gtnh.factoryautomation.blueprint;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.network.BlueprintNetwork;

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
            ItemStack controller = (ItemStack) field(handler.getClass(), "stackForm").get(handler);
            BlueprintData data = BlueprintPreview.capture(world, blocks.keySet(), controller.getDisplayName());
            BlueprintNetwork.importPreview(data, mc.thePlayer.inventory.currentItem);
            mc.thePlayer.closeScreen();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            if (failure instanceof RuntimeException rejected) {
                for (net.minecraft.util.IChatComponent line : BlueprintSummary.chatMessages(rejected))
                    mc.thePlayer.addChatMessage(line);
            } else {
                mc.thePlayer.addChatMessage(new ChatComponentTranslation("factoryautomation.blueprint.nei_failed"));
            }
            if (failure instanceof RuntimeException rejected) FactoryAutomation.LOG
                .error("Cannot copy NEI projection to blueprint: {}", BlueprintSummary.error(-1, rejected), failure);
            else FactoryAutomation.LOG.error("Cannot copy NEI projection to blueprint", failure);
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
