package dev.gtnh.aechinesenumbersprobe;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

import javax.imageio.ImageIO;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL20;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;

/** Disposable game probe, compiled separately and never shipped in the client mod. */
@Mod(modid = "aechinesenumbersprobe", version = "test", acceptableRemoteVersions = "*")
public final class AeChineseNumbersGameProbe {
    private int frames;
    private boolean ran;

    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) {
        FMLCommonHandler.instance().bus().register(this);
    }

    private static Method method(Class<?> type, String... names) throws Exception {
        for (Method m : type.getMethods()) for (String name : names) if (m.getName().equals(name)) return m;
        throw new NoSuchMethodException(type.getName());
    }

    private static Field field(Class<?> type, String... names) throws Exception {
        for (Field f : type.getFields()) for (String name : names) if (f.getName().equals(name)) return f;
        throw new NoSuchFieldException(type.getName());
    }

    @SubscribeEvent public void frame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++frames < 120 || ran) return;
        ran = true;
        Path output = Paths.get(System.getProperty("aechinesenumbers.probe.output"));
        try {
            Files.createDirectories(output);
            Class<?> converter = Class.forName("appeng.util.ReadableNumberConverter");
            Object instance = converter.getField("INSTANCE").get(null);
            long[] quantities = {9999, 10_000, 111_000, 99_999_999, 100_000_000, 999_999_999_999L,
                1_000_000_000_000L, 9_999_999_999_999_999L, 10_000_000_000_000_000L, Long.MAX_VALUE};
            String[] expected = {"9999", "1万", "11.1万", "9999.9万", "1亿", "9999.9亿", "1兆", "9999.9兆", "1京", "922.3京"};
            StringBuilder report = new StringBuilder();
            for (int i = 0; i < quantities.length; i++) {
                for (String mode : new String[] {"toSlimReadableForm", "toWideReadableForm"}) {
                    String actual = (String) converter.getMethod(mode, long.class).invoke(instance, quantities[i]);
                    if (!expected[i].equals(actual)) throw new AssertionError(mode + ": " + actual);
                }
                report.append(quantities[i]).append('=').append(expected[i]).append('\n');
            }
            // The client connects successfully when the remote side has no copy of this mod.
            Object registry = Class.forName("cpw.mods.fml.common.network.NetworkRegistry").getField("INSTANCE").get(null);
            Map<?, ?> holders = (Map<?, ?>) registry.getClass().getMethod("registry").invoke(registry);
            boolean found = false;
            for (Map.Entry<?, ?> entry : holders.entrySet()) {
                if ("aechinesenumbers".equals(method(entry.getKey().getClass(), "getModId").invoke(entry.getKey()))) {
                    found = true;
                    if (!Boolean.TRUE.equals(entry.getValue().getClass().getMethod("check", Map.class, Side.class)
                        .invoke(entry.getValue(), java.util.Collections.emptyMap(), Side.SERVER))) throw new AssertionError("Remote server requires mod");
                }
            }
            if (!found) throw new AssertionError("Mod not registered");
            report.append("remote-without-mod=accepted\n");
            for (String size : new String[] {"SMALL", "DYNAMIC", "LARGE", "LEVEL", "TREE"}) render(output, size, quantities, expected);
            // Force optional target transformation too, not only the shared converter.
            Class.forName("com.glodblock.github.client.gui.GuiLevelTerminal");
            report.append("ae2fc-level-terminal=loaded\n");
            Class.forName("appeng.client.gui.widgets.GuiCraftingTree");
            report.append("ae-crafting-tree=loaded\n");
            Files.write(output.resolve("complete.txt"), report.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { Files.write(output.resolve("failed.txt"), failure.toString().getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) {}
        } finally { shutdown(); }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void render(Path output, String size, long[] quantities, String[] labels) throws Exception {
        Class<?> mcType = Class.forName("net.minecraft.client.Minecraft");
        Object mc = method(mcType, "getMinecraft", "func_71410_x").invoke(null);
        Object font = field(mcType, "fontRenderer", "field_71466_p").get(mc);
        Object textures = method(mcType, "getTextureManager", "func_110434_K").invoke(mc);
        Class<?> itemType = Class.forName("net.minecraft.item.Item");
        Object iron = method(itemType, "getItemById", "func_150899_d").invoke(null, 265);
        Object stack = Class.forName("net.minecraft.item.ItemStack").getConstructor(itemType, int.class, int.class).newInstance(iron, 1, 0);
        Object aeStack = Class.forName("appeng.util.item.AEItemStack").getMethod("create", stack.getClass()).invoke(null, stack);
        Class<?> fontSize = Class.forName("appeng.api.config.TerminalFontSize");
        Object mode = Enum.valueOf((Class) fontSize, size.equals("LEVEL") ? "LARGE" : size.equals("TREE") ? "SMALL" : size);
        Object renderer = Class.forName("appeng.client.render.AppEngRenderItem").getConstructor().newInstance();
        method(renderer.getClass(), "setAeStack").invoke(renderer, aeStack);
        Method overlay = renderer.getClass().getMethod("func_94148_a", font.getClass(), textures.getClass(), stack.getClass(), int.class, int.class, String.class);
        Method icon = method(renderer.getClass(), "renderItemAndEffectIntoGUI", "func_82406_b");
        Method drawText = font.getClass().getMethod("func_78261_a", String.class, int.class, int.class, int.class);
        Method unicode = method(font.getClass(), "getUnicodeFlag", "func_82883_a");
        Method setUnicode = method(font.getClass(), "setUnicodeFlag", "func_78264_a");
        boolean oldUnicode = (Boolean) unicode.invoke(font);
        Object levelGui = null, tree = null;
        Method levelAmount = null, treeAmount = null;
        if (size.equals("LEVEL") || size.equals("TREE")) {
            // Rendering these methods needs no inventory or world. Avoid constructors that expect a live player.
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field singleton = unsafeClass.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
            Object unsafe = singleton.get(null);
            Method allocate = unsafeClass.getMethod("allocateInstance", Class.class);
            if (size.equals("LEVEL")) {
                Class<?> gui = Class.forName("com.glodblock.github.client.gui.GuiLevelTerminal");
                levelGui = allocate.invoke(unsafe, gui);
                levelAmount = gui.getMethod("drawReadableAmount", font.getClass(), long.class, boolean.class, int.class);
            } else {
                Object parent = allocate.invoke(unsafe, Class.forName("appeng.client.gui.implementations.GuiCraftConfirm"));
                Field parentFont = Class.forName("net.minecraft.client.gui.GuiScreen").getDeclaredField("field_146289_q");
                parentFont.setAccessible(true); parentFont.set(parent, font);
                Class<?> treeClass = Class.forName("appeng.client.gui.widgets.GuiCraftingTree");
                tree = treeClass.getConstructor(Class.forName("appeng.client.gui.AEBaseGui"), int.class, int.class, int.class, int.class)
                    .newInstance(parent, 0, 0, 320, 128);
                treeAmount = treeClass.getDeclaredMethod("drawSmallStackCount", int.class, int.class, String.class, int.class);
                treeAmount.setAccessible(true);
            }
        }
        Class<?> framebufferType = Class.forName("net.minecraft.client.shader.Framebuffer");
        int oldFramebuffer = GL11.glGetInteger(36006);
        int oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        Object target = framebufferType.getConstructor(int.class, int.class, boolean.class).newInstance(960, 384, true);
        Class<?> helper = Class.forName("net.minecraft.client.renderer.OpenGlHelper");
        Method useProgram = helper.getMethod("func_153161_d", int.class);
        IntBuffer pixels = BufferUtils.createIntBuffer(960 * 384);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix();
        try {
            useProgram.invoke(null, 0);
            method(framebufferType, "setFramebufferColor", "func_147604_a").invoke(target, 0.12f, 0.13f, 0.15f, 1f);
            method(framebufferType, "framebufferClear", "func_147614_f").invoke(target);
            method(framebufferType, "bindFramebuffer", "func_147610_a").invoke(target, true);
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, 320, 128, 0, 1000, 3000);
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity(); GL11.glTranslatef(0, 0, -2000);
            GL11.glDisable(GL11.GL_SCISSOR_TEST); GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            setUnicode.invoke(font, false);
            drawText.invoke(font, "AE Chinese Numbers / " + size, 6, 5, 0xFFFFFF);
            for (int i = 0; i < quantities.length; i++) {
                int x = 8 + (i % 5) * 62, y = 27 + (i / 5) * 45;
                icon.invoke(renderer, font, textures, stack, x, y);
                method(aeStack.getClass(), "setStackSize").invoke(aeStack, quantities[i]);
                // Renderer gets its font mode from AEConfig: set only this test client's in-memory setting.
                Object config = Class.forName("appeng.core.AEConfig").getField("instance").get(null);
                Object settings = method(config.getClass(), "getConfigManager").invoke(config);
                Object setting = Enum.valueOf((Class) Class.forName("appeng.api.config.Settings"), "TERMINAL_FONT_SIZE");
                method(settings.getClass(), "registerSetting").invoke(settings, setting, mode);
                if (levelGui != null) {
                    GL11.glPushMatrix();
                    try {
                        GL11.glTranslatef(x, y, 0);
                        levelAmount.invoke(levelGui, font, quantities[i], true, 0xFFFFFF);
                    } finally { GL11.glPopMatrix(); }
                } else if (tree != null) {
                    treeAmount.invoke(tree, x, y, labels[i], 0xFFFFFF);
                } else overlay.invoke(renderer, font, textures, stack, x, y, null);
                if ((Boolean) unicode.invoke(font)) throw new AssertionError("Font state leaked");
                if (((Number) method(aeStack.getClass(), "getStackSize").invoke(aeStack)).longValue() != quantities[i]) throw new AssertionError("Inventory changed");
                drawText.invoke(font, labels[i], x, y + 20, 0xC8D3DD);
            }
            GL11.glReadPixels(0, 0, 960, 384, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
        } finally {
            setUnicode.invoke(font, oldUnicode);
            method(framebufferType, "deleteFramebuffer", "func_147608_a").invoke(target);
            helper.getMethod("func_153171_g", int.class, int.class).invoke(null, helper.getField("field_153198_e").getInt(null), oldFramebuffer);
            useProgram.invoke(null, oldProgram);
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopAttrib();
        }
        int[] values = new int[960 * 384]; pixels.get(values);
        BufferedImage image = new BufferedImage(960, 384, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 384; y++) image.setRGB(0, y, 960, 1, values, (383 - y) * 960, 960);
        ImageIO.write(image, "png", output.resolve(size.toLowerCase() + ".png").toFile());
    }

    private static void shutdown() {
        try {
            Class<?> mc = Class.forName("net.minecraft.client.Minecraft");
            method(mc, "shutdown", "func_71400_g").invoke(method(mc, "getMinecraft", "func_71410_x").invoke(null));
        } catch (Exception failure) { failure.printStackTrace(); }
    }
}
