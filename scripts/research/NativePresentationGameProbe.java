package dev.gtnh.presentationprobe;

import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Disposable native game validation mod. Never bundled in either product JAR. */
@Mod(modid = "presentationrenderprobe", version = "test", acceptableRemoteVersions = "*")
public final class NativePresentationGameProbe {

    private final List<Object[]> samples = new ArrayList<>();
    private Path output;
    private Method render;
    private boolean initialized;
    private int frames, index;

    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) {
        FMLCommonHandler.instance().bus().register(this);
    }

    private static Method method(Class<?> type, String... names) throws Exception {
        for (Method m : type.getMethods()) for (String name : names) if (m.getName().equals(name)) return m;
        throw new NoSuchMethodException(type.getName());
    }

    @SubscribeEvent public void frame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++frames < 60) return;
        try {
            if (!initialized) {
                initialized = true;
                output = Paths.get(System.getProperty("presentation.probe.output"));
                Files.createDirectories(output);
                render = Class.forName("dev.gtnh.factoryautomation.client.NativePresentationRenderer").getDeclaredMethods()[0];
                for (Method m : render.getDeclaringClass().getDeclaredMethods()) if (m.getName().equals("render") && m.getParameterTypes().length == 2) render = m;
                render.setAccessible(true);
                Class<?> itemType = Class.forName("net.minecraft.item.Item");
                Object registry = null;
                for (java.lang.reflect.Field field : itemType.getFields()) if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) && Iterable.class.isAssignableFrom(field.getType())) registry = field.get(null);
                Method name = method(registry.getClass(), "getNameForObject", "func_148750_c");
                java.util.Map<String, Integer> counts = new java.util.HashMap<>();
                for (Object item : (Iterable<?>) registry) {
                    String id = String.valueOf(name.invoke(registry, item));
                    String mod = id.split(":")[0].toLowerCase();
                    boolean chosen = id.equals("minecraft:iron_ingot") || id.equals("minecraft:stone") || id.equals("gregtech:gt.blockmachines");
                    if (java.util.Arrays.asList("ic2", "miscutils", "galacticraftcore", "galaxyspace", "ae2fc").contains(mod) && counts.getOrDefault(mod, 0) < 3) { chosen = true; counts.put(mod, counts.getOrDefault(mod, 0) + 1); }
                    if (chosen) samples.add(new Object[] {id, render.getParameterTypes()[0].getConstructor(itemType, int.class, int.class).newInstance(item, 1, id.equals("gregtech:gt.blockmachines") ? 214 : 0), null});
                }
                Class<?> api = Class.forName("gregtech.api.GregTechAPI");
                Object[] machines = (Object[]) api.getField("METATILEENTITIES").get(null);
                int cables = 0;
                for (Object machine : machines) if (machine != null && machine.getClass().getSimpleName().contains("Cable") && cables++ < 4)
                    samples.add(new Object[] {"native-cable-" + cables, method(machine.getClass(), "getStackForm").invoke(machine, 1L), null});
                Class<?> fluids = Class.forName("net.minecraftforge.fluids.FluidRegistry");
                Object water = fluids.getMethod("getFluid", String.class).invoke(null, "water");
                Class<?> fluidType = Class.forName("net.minecraftforge.fluids.Fluid");
                samples.add(new Object[] {"fluid-water", null, render.getParameterTypes()[1].getConstructor(fluidType, int.class).newInstance(water, 1000)});
                if (Boolean.getBoolean("presentation.probe.categories")) {
                    samples.clear();
                    java.util.Map<?,?> maps = (java.util.Map<?,?>) Class.forName("gregtech.api.recipe.RecipeMap").getField("ALL_RECIPE_MAPS").get(null);
                    for (Object id : maps.keySet()) {
                        String category = String.valueOf(id);
                        if (category.toLowerCase().contains("assembly") || category.toLowerCase().contains("research")) samples.add(new Object[] {category, null, null});
                    }
                }
            }
            if (index >= samples.size()) {
                Files.write(output.resolve("complete.txt"), ("Rendered " + index + " samples").getBytes(StandardCharsets.UTF_8));
                shutdown();return;
            }
            Object[] sample = samples.get(index++);
            long start = System.nanoTime();
            String display;
            BufferedImage image;
            if (Boolean.getBoolean("presentation.probe.categories")) {
                Object descriptor = Class.forName("com.google.gson.JsonObject").getConstructor().newInstance();
                descriptor.getClass().getMethod("addProperty", String.class, String.class).invoke(descriptor, "recipeCategory", String.valueOf(sample[0]));
                Class<?> textType = Class.forName("dev.gtnh.factoryautomation.client.NativePresentationText");
                java.lang.reflect.Constructor<?> constructor = textType.getDeclaredConstructor(descriptor.getClass());
                constructor.setAccessible(true);
                Object text = constructor.newInstance(descriptor);
                java.lang.reflect.Field field = textType.getDeclaredField("data");field.setAccessible(true);
                Object data = field.get(text);display = String.valueOf(data.getClass().getField("name").get(data));
                field = textType.getDeclaredField("category");field.setAccessible(true);
                Object category = field.get(text);
                Method draw = category.getClass().getDeclaredMethod("render");draw.setAccessible(true);
                try {
                    image = (BufferedImage) draw.invoke(category);
                } catch (java.lang.reflect.InvocationTargetException unavailable) {
                    Files.write(output.resolve(index + ".txt"), (sample[0] + "\n" + display + "\nicon-unavailable=" + unavailable.getCause()).getBytes(StandardCharsets.UTF_8));
                    return;
                }
            } else {
                image = (BufferedImage) render.invoke(null, sample[1], sample[2]);
                display = sample[1] != null ? String.valueOf(method(sample[1].getClass(), "getDisplayName", "func_82833_r").invoke(sample[1])) : "water";
            }
            long elapsed = (System.nanoTime() - start) / 1000000;
            ImageIO.write(image, "png", output.resolve(index + ".png").toFile());
            Files.write(output.resolve(index + ".txt"), (sample[0] + "\n" + display + "\nrender-ms=" + elapsed).getBytes(StandardCharsets.UTF_8));
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { if (output != null) Files.write(output.resolve("failed.txt"), failure.toString().getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) {}
            shutdown();
        }
    }

    private static void shutdown() {
        try {
            Class<?> mc = Class.forName("net.minecraft.client.Minecraft");
            Object instance = method(mc, "getMinecraft", "func_71410_x").invoke(null);
            method(mc, "shutdown", "func_71400_g").invoke(instance);
        } catch (Throwable failure) { failure.printStackTrace(); }
    }
}
