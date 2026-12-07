package dev.gtnh.naquadahfuelprobe;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Isolated full-pack registry test. Exits at loadComplete, before opening any world. */
@Mod(
        modid = "naquadahfuelprobe",
        version = "test",
        dependencies = "required-after:factoryautomation;after:TwistSpaceTechnology")
public final class NaquadahFuelProbe {
    private final List<String> report = new ArrayList<>();
    private int checks;
    private Class<?> stack, fluid;

    private static Class<?> type(String name) throws Exception {
        return Class.forName(name);
    }

    private static Object field(Object object, String name) throws Exception {
        return object.getClass().getField(name).get(object);
    }

    private static int number(Object object, String name) throws Exception {
        return ((Number) field(object, name)).intValue();
    }

    private static Object material(String owner, String name) throws Exception {
        return type(owner).getField(name).get(null);
    }

    private static Object dust(String name, int count) throws Exception {
        Object material = material("gregtech.api.enums.Materials", name);
        return material.getClass().getMethod("getDust", int.class).invoke(material, count);
    }

    private Object array(Class<?> kind, Object... entries) {
        Object result = Array.newInstance(kind, entries.length);
        for (int i = 0; i < entries.length; i++) Array.set(result, i, entries[i]);
        return result;
    }

    private static Method method(Class<?> owner, String named, String srg, Class<?>... args)
            throws Exception {
        try {
            return owner.getMethod(named, args);
        } catch (NoSuchMethodException ex) {
            return owner.getMethod(srg, args);
        }
    }

    private Object copy(Object item) throws Exception {
        return method(stack, "copy", "func_77946_l").invoke(item);
    }

    private Field count() throws Exception {
        try {
            return stack.getField("stackSize");
        } catch (NoSuchFieldException ex) {
            return stack.getField("field_77994_a");
        }
    }

    private Object amount(Object item, int amount) throws Exception {
        Object result = copy(item);
        count().setInt(result, amount);
        return result;
    }

    private void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        report.add("PASS " + message);
        checks++;
    }

    private int fluidAmount(Object recipe, String name) throws Exception {
        int result = 0;
        for (Object output : (Object[]) field(recipe, "mFluidOutputs")) {
            Object actual = output.getClass().getMethod("getFluid").invoke(output);
            if (name.equals(actual.getClass().getMethod("getName").invoke(actual)))
                result += number(output, "amount");
        }
        return result;
    }

    private Object fluidOf(String name, int amount) throws Exception {
        Object material = material("goodgenerator.items.GGMaterial", name);
        return material.getClass().getMethod("getFluidOrGas", int.class).invoke(material, amount);
    }

    private String fluidName(String name) throws Exception {
        Object actual = fluidOf(name, 1).getClass().getMethod("getFluid").invoke(fluidOf(name, 1));
        return (String) actual.getClass().getMethod("getName").invoke(actual);
    }

    private Object find(Object map, Object items, Object fluids, long voltage) throws Exception {
        Object query = map.getClass().getMethod("findRecipeQuery").invoke(map);
        query.getClass().getMethod("items", items.getClass()).invoke(query, items);
        query.getClass().getMethod("fluids", fluids.getClass()).invoke(query, fluids);
        query.getClass().getMethod("voltage", long.class).invoke(query, voltage);
        return query.getClass().getMethod("find").invoke(query);
    }

    private String fingerprint(Object recipe) throws Exception {
        return Arrays.deepToString((Object[]) field(recipe, "mInputs"))
                + Arrays.deepToString((Object[]) field(recipe, "mOutputs"))
                + Arrays.toString((int[]) field(recipe, "mOutputChances"))
                + Arrays.deepToString((Object[]) field(recipe, "mFluidInputs"))
                + Arrays.deepToString((Object[]) field(recipe, "mFluidOutputs"))
                + number(recipe, "mDuration")
                + "/"
                + number(recipe, "mEUt")
                + "/"
                + number(recipe, "mSpecialValue");
    }

    @Mod.EventHandler
    public void loaded(FMLLoadCompleteEvent event) throws Exception {
        int exitCode = 0;
        try {
            verify();
        } catch (Throwable error) {
            exitCode = 1;
            error.printStackTrace();
            report.add("FAIL " + error);
        }
        report.add("Checks=" + checks + "; native GTNH 2.9.2 registry; no world opened.");
        Path output = Paths.get(System.getProperty("naquadah.probe.output"));
        Files.createDirectories(output);
        Files.write(
                output.resolve(exitCode == 0 ? "complete.txt" : "failed.txt"),
                report,
                StandardCharsets.UTF_8);
        // This JVM is created only for this probe. Do not let Forge proceed to load any save.
        System.out.println("NAQUADAH_PROBE_EXIT=" + exitCode);
        System.out.flush();
        System.err.flush();
        Object common =
                type("cpw.mods.fml.common.FMLCommonHandler").getMethod("instance").invoke(null);
        common.getClass()
                .getMethod("exitJava", int.class, boolean.class)
                .invoke(common, exitCode, false);
    }

    private void verify() throws Exception {
        stack = type("net.minecraft.item.ItemStack");
        fluid = type("net.minecraftforge.fluids.FluidStack");
        Map<?, ?> maps =
                (Map<?, ?>)
                        type("gregtech.api.recipe.RecipeMap").getField("ALL_RECIPE_MAPS").get(null);
        // Resolve independently through TST's actual machine recipe-map field.
        Object map =
                type("com.Nxer.TwistSpaceTechnology.common.recipeMap.GTCMRecipe")
                        .getField("IntensifyChemicalDistorterRecipeMap")
                        .get(null);
        require(map != null, "Deep chemical distorter recipe map registered");
        require(
                maps.get(field(map, "unlocalizedName")) == map,
                "Test uses TST's actual registered map");
        Collection<?> recipes =
                (Collection<?>) map.getClass().getMethod("getAllRecipes").invoke(map);
        List<String> before = new ArrayList<>();
        for (Object recipe : recipes) before.add(fingerprint(recipe));
        for (boolean naquadria : new boolean[] {false, true}) {
            Object powder = dust(naquadria ? "Naquadria" : "NaquadahEnriched", naquadria ? 8 : 16);
            Object lime = dust("Quicklime", 16);
            Object circuit =
                    type("gregtech.api.util.GTUtility")
                            .getMethod("getIntegratedCircuit", int.class)
                            .invoke(null, 16);
            Object acid;
            if (naquadria) acid = fluidOf("fluoroantimonicAcid", 1000);
            else {
                Object hf = material("gregtech.api.enums.Materials", "HydrofluoricAcid");
                acid = hf.getClass().getMethod("getFluid", long.class).invoke(hf, 3000L);
            }
            Object inputs = array(stack, powder, lime, circuit), fluids = array(fluid, acid);
            long voltage = naquadria ? 3840 : 1920;
            Object recipe = find(map, inputs, fluids, voltage);
            String label = naquadria ? "Naquadria" : "Enriched Naquadah";
            require(recipe != null, label + " recipe found by native lookup with exact inputs");
            require(
                    number(recipe, "mEUt") == voltage
                            && number(recipe, "mDuration") == (naquadria ? 1454 : 4708),
                    label + " time and power conserve upstream energy");
            require(number(recipe, "mSpecialValue") == 9900, label + " requires 9900 K");
            require(
                    fluidAmount(recipe, fluidName("lightNaquadahFuel")) == 500,
                    label + " outputs 500 L light fuel");
            require(
                    fluidAmount(recipe, fluidName("heavyNaquadahFuel")) == 250,
                    label + " outputs 250 L heavy fuel");
            require(
                    fluidAmount(recipe, fluidName("naquadahAsphalt")) == 100
                            && fluidAmount(recipe, fluidName("naquadahGas")) == 3000
                            && fluidAmount(recipe, "water") == 500,
                    label + " preserves asphalt, gas and water");
            Object[] outputs = (Object[]) field(recipe, "mOutputs");
            require(
                    outputs.length == 15,
                    label + " retains 3 deterministic outputs and 12 independent sludge rolls");
            int[] amounts = {4, 2, 1, 1, 1, 1}, chances = {8000, 7500, 5000, 2000, 500, 100};
            Method chance = recipe.getClass().getMethod("getOutputChance", int.class);
            for (int i = 0; i < 3; i++)
                require(
                        ((Integer) chance.invoke(recipe, i)) == 10000,
                        label + " deterministic byproduct " + i);
            for (int i = 0; i < 12; i++)
                require(
                        count().getInt(outputs[i + 3]) == amounts[i % 6]
                                && ((Integer) chance.invoke(recipe, i + 3)) == chances[i % 6],
                        label + " sludge roll " + i + " retains original amount and chance");
            require(
                    count().getInt(outputs[0]) == (naquadria ? 17 : 3)
                            && count().getInt(outputs[1]) == 2
                            && count().getInt(outputs[2]) == 8,
                    label + " deterministic byproduct quantities retained");
            require(
                    find(map, inputs, fluids, voltage - 1) == null,
                    label + " rejects insufficient voltage");
            require(
                    find(
                                    map,
                                    array(
                                            stack,
                                            amount(powder, count().getInt(powder) - 1),
                                            lime,
                                            circuit),
                                    fluids,
                                    voltage)
                            == null,
                    label + " rejects insufficient primary powder");
            require(
                    find(map, array(stack, powder, amount(lime, 15), circuit), fluids, voltage)
                            == null,
                    label + " rejects 15 quicklime");
            Object shortAcid = acid.getClass().getMethod("copy").invoke(acid);
            shortAcid.getClass().getField("amount").setInt(shortAcid, number(acid, "amount") - 1);
            require(
                    find(map, inputs, array(fluid, shortAcid), voltage) == null,
                    label + " rejects insufficient acid");
            Object splitInputs =
                    array(
                            stack,
                            amount(powder, count().getInt(powder) / 2),
                            amount(powder, count().getInt(powder) / 2),
                            amount(lime, 8),
                            amount(lime, 8),
                            copy(circuit));
            Object splitFluids = array(fluid, acid.getClass().getMethod("copy").invoke(acid));
            require(
                    find(map, splitInputs, splitFluids, voltage) != null,
                    label + " supports split input stacks");
            Method consume =
                    recipe.getClass()
                            .getMethod(
                                    "isRecipeInputEqual",
                                    boolean.class,
                                    splitFluids.getClass(),
                                    splitInputs.getClass());
            require(
                    (Boolean) consume.invoke(recipe, true, splitFluids, splitInputs),
                    label + " native recipe consumes exact split-stack inputs");
            Object[] consumed = (Object[]) splitInputs;
            require(
                    count().getInt(consumed[0])
                                    + count().getInt(consumed[1])
                                    + count().getInt(consumed[2])
                                    + count().getInt(consumed[3])
                            == 0,
                    label + " powders and quicklime fully consumed");
            require(
                    count().getInt(consumed[4]) == count().getInt(circuit),
                    label + " circuit retained");
            require(
                    number(((Object[]) splitFluids)[0], "amount") == 0,
                    label + " exact acid consumed");
            report.add("RECIPE " + label + " " + fingerprint(recipe));
        }
        type("dev.gtnh.factoryautomation.compat.NaquadahFuelRecipes")
                .getMethod("register")
                .invoke(null);
        Collection<?> after = (Collection<?>) map.getClass().getMethod("getAllRecipes").invoke(map);
        List<String> current = new ArrayList<>();
        for (Object recipe : after) current.add(fingerprint(recipe));
        require(
                before.equals(current),
                "Repeated registration adds no duplicate and changes no recipe");
        @SuppressWarnings("unchecked")
        Map<String, Object> registry = (Map<String, Object>) maps;
        String modernKey = "tst.recipe.IntensifyChemicalDistorterRecipeMap.name";
        String legacyKey = "tst.common.recipe.IntensifyChemicalDistorterRecipeMap.name";
        Object modern = registry.remove(modernKey), legacy = registry.put(legacyKey, map);
        try {
            type("dev.gtnh.factoryautomation.compat.NaquadahFuelRecipes")
                    .getMethod("register")
                    .invoke(null);
            require(
                    ((Collection<?>) map.getClass().getMethod("getAllRecipes").invoke(map)).size()
                            == before.size(),
                    "Legacy TST map-key fallback does not duplicate existing recipes");
        } finally {
            registry.remove(legacyKey);
            if (legacy != null) registry.put(legacyKey, legacy);
            if (modern != null) registry.put(modernKey, modern);
        }
        Object common =
                type("cpw.mods.fml.common.FMLCommonHandler").getMethod("instance").invoke(null);
        Object server = common.getClass().getMethod("getMinecraftServerInstance").invoke(common);
        Field worlds;
        try {
            worlds = server.getClass().getField("worldServers");
        } catch (NoSuchFieldException ex) {
            worlds = server.getClass().getField("field_71305_c");
        }
        Object[] loadedWorlds = (Object[]) worlds.get(server);
        require(
                loadedWorlds == null
                        || Arrays.stream(loadedWorlds).allMatch(java.util.Objects::isNull),
                "No WorldServer instance loaded");
        // Some mods create configuration directories and session.lock before any world is loaded.
        require(
                Files.notExists(Paths.get("world", "level.dat"))
                        && Files.notExists(Paths.get("world", "level.dat_old"))
                        && Files.notExists(Paths.get("world", "region")),
                "No saved level or terrain chunks generated");
    }
}
