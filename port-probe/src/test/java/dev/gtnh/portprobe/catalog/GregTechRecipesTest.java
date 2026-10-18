package dev.gtnh.portprobe.catalog;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebPresentationTest;
import dev.gtnh.portprobe.api.web.WebRecipes;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMapBackend;
import gregtech.api.util.GTRecipe;

/** Exercises the native GT output iterator and shared recipe query, without loading a modpack or renderer. */
public class GregTechRecipesTest {

    private Map<String, RecipeMap<?>> previousMaps;
    private List<Supplier<Iterator<WebRecipes.Entry>>> previousSources;
    private String previousThread;

    @BeforeClass
    public static void fluids() throws Exception {
        WebPresentationTest.vanillaFluidFixture();
    }

    @SuppressWarnings("unchecked")
    private static List<Supplier<Iterator<WebRecipes.Entry>>> sources() throws Exception {
        Field field = WebRecipes.class.getDeclaredField("sources");
        field.setAccessible(true);
        return (List<Supplier<Iterator<WebRecipes.Entry>>>) field.get(null);
    }

    @Before
    public void isolate() throws Exception {
        previousMaps = new HashMap<>(RecipeMap.ALL_RECIPE_MAPS);
        RecipeMap.ALL_RECIPE_MAPS.clear();
        previousSources = new ArrayList<>(sources());
        sources().clear();
        previousThread = Thread.currentThread()
            .getName();
        Thread.currentThread()
            .setName("Server thread");
        WebCatalog.clear();
        WebRecipes.clear();
    }

    @After
    public void restore() throws Exception {
        WebRecipes.clear();
        WebCatalog.clear();
        RecipeMap.ALL_RECIPE_MAPS.clear();
        RecipeMap.ALL_RECIPE_MAPS.putAll(previousMaps);
        sources().clear();
        sources().addAll(previousSources);
        Thread.currentThread()
            .setName(previousThread);
    }

    @Test
    public void rawMaterialUsesIncludeEveryProductOnceAndKeepExactItemAndFluidIdentity() throws Exception {
        ItemStack material = item(), product = item();
        FluidStack gas = fluid("input_gas", 1000), liquid = fluid("product_liquid", 144);
        GTRecipe mixed = recipe(new ItemStack[] { product }, new FluidStack[] { liquid });
        mixed.mInputs = new ItemStack[] { material, material.copy() };
        mixed.mFluidInputs = new FluidStack[] { gas, gas.copy() };
        index(Collections.singletonList(mixed));
        for (String key : new String[] { WebCatalog.key(material), WebCatalog.key(gas) }) {
            JsonObject input = new JsonObject();
            input.addProperty("item", key);
            input.addProperty("mode", "uses");
            JsonObject result = WebRecipes.query(input);
            assertEquals(
                1,
                result.get("total")
                    .getAsInt());
            JsonObject row = result.getAsJsonArray("recipes")
                .get(0)
                .getAsJsonObject();
            assertEquals(
                1,
                row.getAsJsonArray("outputs")
                    .size());
            assertEquals(
                1,
                row.getAsJsonArray("fluidOutputs")
                    .size());
            assertEquals(
                0,
                query(key, "", 0).get("total")
                    .getAsInt());
        }
        ItemStack otherMaterial = material.copy();
        otherMaterial.setItemDamage(1);
        JsonObject input = new JsonObject();
        input.addProperty("item", WebCatalog.key(otherMaterial));
        input.addProperty("mode", "uses");
        assertEquals(
            0,
            WebRecipes.query(input)
                .get("total")
                .getAsInt());
        FluidStack variant = gas.copy();
        variant.tag = new NBTTagCompound();
        variant.tag.setString("variant", "different");
        input.addProperty("item", WebCatalog.key(variant));
        assertEquals(
            0,
            WebRecipes.query(input)
                .get("total")
                .getAsInt());
    }

    @Test
    public void fluidExtractorRecipeEnablesAutoPatternAndKeepsTheSelectedNativeFluidGoal() throws Exception {
        ItemStack sand = item();
        FluidStack glass = fluid("molten_glass", 144);
        GTRecipe extractor = recipe(new ItemStack[0], new FluidStack[] { glass });
        extractor.mInputs = new ItemStack[] { sand };
        index(Collections.singletonList(extractor));
        JsonObject row = query(WebCatalog.key(glass), "", 0).getAsJsonArray("recipes")
            .get(0)
            .getAsJsonObject();
        assertTrue(
            row.get("autoPattern")
                .getAsBoolean());
        WebRecipes.Entry entry = WebRecipes.require(
            row.get("id")
                .getAsString());
        assertSame(extractor, entry.nativeRecipe());
        assertNull(entry.output());
        assertTrue(glass.isFluidEqual(entry.fluidOutput()));
        assertEquals(144, entry.fluidOutput().amount);
        assertEquals(
            1,
            row.getAsJsonArray("inputs")
                .size());
        assertEquals(
            0,
            row.getAsJsonArray("outputs")
                .size());
    }

    @Test
    public void pureFluidFusionRecipeIsQueryableFromInventoryAndCatalogWithAllNativeIngredients() throws Exception {
        FluidStack bismuth = fluid("bismuth_plasma", 144), first = fluid("first_plasma", 72),
            second = fluid("second_plasma", 72);
        GTRecipe fusion = recipe(new ItemStack[0], new FluidStack[] { bismuth });
        fusion.mFluidInputs = new FluidStack[] { first, second };
        fusion.mEUt = 98304;
        fusion.mDuration = 16;
        index(Collections.singletonList(fusion));

        for (String key : new String[] { "fluid:" + bismuth.getFluid()
            .getName(), WebCatalog.key(bismuth) }) {
            JsonObject result = query(key, "", 0);
            assertEquals(
                1,
                result.get("total")
                    .getAsInt());
            JsonObject row = result.getAsJsonArray("recipes")
                .get(0)
                .getAsJsonObject();
            assertEquals(
                0,
                row.getAsJsonArray("outputs")
                    .size());
            assertEquals(
                2,
                row.getAsJsonArray("fluidInputs")
                    .size());
            assertEquals(
                "144",
                row.getAsJsonArray("fluidOutputs")
                    .get(0)
                    .getAsJsonObject()
                    .get("amount")
                    .getAsString());
            assertEquals(
                "98304",
                row.get("eut")
                    .getAsString());
            assertEquals(
                16,
                row.get("durationTicks")
                    .getAsInt());
            assertTrue(
                row.get("autoPattern")
                    .getAsBoolean());
            assertSame(
                fusion,
                WebRecipes.require(
                    row.get("id")
                        .getAsString())
                    .nativeRecipe());
        }
        JsonObject params = new JsonObject();
        params.addProperty("type", "all");
        params.addProperty(
            "q",
            bismuth.getFluid()
                .getName());
        JsonArray fluids = WebCatalog.search(params)
            .getAsJsonArray("items");
        assertEquals(1, fluids.size());
        assertTrue(
            fluids.get(0)
                .getAsJsonObject()
                .get("fluid")
                .getAsBoolean());
        assertEquals(
            0,
            query(
                "fluid:" + first.getFluid()
                    .getName(),
                "",
                0).get("total")
                    .getAsInt());
    }

    @Test
    public void mixedOutputsAreIndexedByEveryItemAndFluidWithTheirOriginalAmountsAndChances() throws Exception {
        ItemStack product = item();
        FluidStack first = fluid("mixed_first", 500), second = fluid("mixed_second", 750);
        GTRecipe mixed = recipe(new ItemStack[] { product }, new FluidStack[] { first, null, second });
        mixed.mFluidOutputChances = new int[] { 10000, 10000, 2500 };
        index(Collections.singletonList(mixed));
        for (String key : new String[] { WebCatalog.key(product), WebCatalog.key(first), WebCatalog.key(second) }) {
            JsonObject result = query(key, "", 0);
            assertEquals(
                1,
                result.get("total")
                    .getAsInt());
            JsonObject row = result.getAsJsonArray("recipes")
                .get(0)
                .getAsJsonObject();
            assertEquals(
                1,
                row.getAsJsonArray("outputs")
                    .size());
            JsonArray fluids = row.getAsJsonArray("fluidOutputs");
            assertEquals(2, fluids.size());
            assertEquals(
                "750",
                fluids.get(1)
                    .getAsJsonObject()
                    .get("amount")
                    .getAsString());
            assertEquals(
                2500,
                fluids.get(1)
                    .getAsJsonObject()
                    .get("chance")
                    .getAsInt());
            assertTrue(
                row.get("autoPattern")
                    .getAsBoolean());
        }
        assertEquals(
            1,
            WebCatalog.search(new JsonObject())
                .get("total")
                .getAsInt());
        JsonObject params = new JsonObject();
        params.addProperty("type", "all");
        assertEquals(
            3,
            WebCatalog.search(params)
                .get("total")
                .getAsInt());
    }

    @Test
    public void fluidNbtVariantsAreDistinctAndPlayerOnlyVariantsStayOutOfPublicRecipePicker() throws Exception {
        FluidStack first = fluid("tagged", 10), second = first.copy();
        first.tag = new NBTTagCompound();
        first.tag.setString("variant", "first");
        second.tag = new NBTTagCompound();
        second.tag.setString("variant", "second");
        index(
            Arrays.asList(
                recipe(new ItemStack[0], new FluidStack[] { first }),
                recipe(new ItemStack[0], new FluidStack[] { second })));
        String firstKey = WebCatalog.describe(first, 10)
            .get("key")
            .getAsString();
        String secondKey = WebCatalog.describe(second, 10)
            .get("key")
            .getAsString();
        assertNotEquals(firstKey, secondKey);
        assertEquals(
            1,
            query(firstKey, "", 0).get("total")
                .getAsInt());
        assertEquals(
            1,
            query(secondKey, "", 0).get("total")
                .getAsInt());
        FluidStack detached = WebCatalog.fluid(WebCatalog.key(first));
        detached.tag.setString("variant", "changed");
        assertEquals("first", WebCatalog.fluid(firstKey).tag.getString("variant"));
        FluidStack privateVariant = first.copy();
        privateVariant.tag.setString("variant", "private");
        WebCatalog.describe(privateVariant, 1);
        JsonObject params = new JsonObject();
        params.addProperty("type", "all");
        assertEquals(
            2,
            WebCatalog.search(params)
                .get("total")
                .getAsInt());
        assertFalse(WebCatalog.presentationPublic(WebCatalog.key(privateVariant)));
    }

    @Test
    public void recipeFiltersCombineMachineProductsAndIngredientsBeforePagination() throws Exception {
        ItemStack product = item().setStackDisplayName("铜板"), byproduct = item().setStackDisplayName("铁粉");
        ItemStack copper = item().setStackDisplayName("铜锭"), tin = item().setStackDisplayName("锡锭");
        FluidStack gas = fluid("filter_hydrogen", 1000), liquid = fluid("filter_water", 144);
        List<GTRecipe> recipes = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            GTRecipe recipe = recipe(new ItemStack[] { product, byproduct }, new FluidStack[] { liquid });
            recipe.mInputs = new ItemStack[] { i < 14 ? copper : tin };
            recipe.mFluidInputs = new FluidStack[] { gas };
            recipes.add(recipe);
        }
        index(recipes);
        JsonObject params = new JsonObject();
        params.addProperty("item", WebCatalog.key(product));
        params.addProperty("q", "web_fluid_fixture");
        params.addProperty("output", "tiefen");
        params.addProperty("input", "tongding");
        params.addProperty("page", 1);
        JsonObject result = WebRecipes.query(params);
        assertEquals(
            14,
            result.get("total")
                .getAsInt());
        assertEquals(
            2,
            result.getAsJsonArray("recipes")
                .size());
        params.addProperty("page", 0);
        params.addProperty("output", "filter_water");
        params.addProperty("input", "filter_hydrogen");
        assertEquals(
            15,
            WebRecipes.query(params)
                .get("total")
                .getAsInt());
        params.addProperty("output", "不存在的产物");
        assertEquals(
            0,
            WebRecipes.query(params)
                .get("total")
                .getAsInt());
        params.addProperty("output", "铜板");
        params.addProperty("input", "锡锭");
        assertEquals(
            1,
            WebRecipes.query(params)
                .get("total")
                .getAsInt());
        params.addProperty("mode", "uses");
        params.addProperty("item", WebCatalog.key(tin));
        assertEquals(
            1,
            WebRecipes.query(params)
                .get("total")
                .getAsInt());
        params.addProperty("q", "不存在的机器");
        assertEquals(
            0,
            WebRecipes.query(params)
                .get("total")
                .getAsInt());
        params.addProperty("q", "");
        params.addProperty("input", "  ");
        params.addProperty("output", " ");
        assertEquals(
            1,
            WebRecipes.query(params)
                .get("total")
                .getAsInt());
    }

    @Test
    public void recipeIngredientSearchChecksEveryOreDictionaryAlternative() throws Exception {
        ItemStack product = item().setStackDisplayName("合金板"), first = item().setStackDisplayName("铜锭");
        ItemStack second = item().setStackDisplayName("黄铜锭");
        WebRecipes.register(() -> Collections.<WebRecipes.Entry>singletonList(new WebRecipes.Entry() {

            public ItemStack output() {
                return product;
            }

            public Object[] itemInputs() {
                return new Object[] { Arrays.asList(first, second) };
            }

            public String machine() {
                return "工作台";
            }

            public JsonObject describe() {
                JsonObject row = new JsonObject();
                row.addProperty("machine", machine());
                row.add("inputs", WebRecipes.ingredients(itemInputs()));
                JsonArray outputs = new JsonArray();
                outputs.add(WebCatalog.describe(product, 1));
                row.add("outputs", outputs);
                return row;
            }
        })
            .iterator());
        WebRecipes.start();
        for (int i = 0; i < 20; i++) WebRecipes.tick();
        JsonObject params = new JsonObject();
        params.addProperty("item", WebCatalog.key(product));
        params.addProperty("input", "huangtong");
        assertEquals(
            1,
            WebRecipes.query(params)
                .get("total")
                .getAsInt());
        params.addProperty("input", "不存在的原料");
        assertEquals(
            0,
            WebRecipes.query(params)
                .get("total")
                .getAsInt());
    }

    @Test
    public void fluidRecipesKeepMachineFilteringPaginationAndIndexLifecycle() throws Exception {
        FluidStack product = fluid("pages", 1);
        List<GTRecipe> recipes = new ArrayList<>();
        for (int i = 0; i < 14; i++) recipes.add(recipe(new ItemStack[0], new FluidStack[] { product }));
        index(recipes);
        JsonObject result = query(WebCatalog.key(product), "web_fluid_fixture", 1);
        assertEquals(
            14,
            result.get("total")
                .getAsInt());
        assertEquals(
            2,
            result.getAsJsonArray("recipes")
                .size());
        assertEquals(
            0,
            query(WebCatalog.key(product), "no_matching_machine", 0).get("total")
                .getAsInt());
        String id = result.getAsJsonArray("recipes")
            .get(0)
            .getAsJsonObject()
            .get("id")
            .getAsString();
        WebRecipes.start();
        assertEquals(
            0,
            query(WebCatalog.key(product), "", 0).get("total")
                .getAsInt());
        assertThrows(WebFailure.class, () -> WebRecipes.require(id));
        WebRecipes.clear();
        assertEquals(
            0,
            query(WebCatalog.key(product), "", 0).get("total")
                .getAsInt());
    }

    private static JsonObject query(String key, String text, int page) {
        JsonObject params = new JsonObject();
        params.addProperty("item", key);
        params.addProperty("q", text);
        params.addProperty("page", page);
        return WebRecipes.query(params);
    }

    private static void index(List<GTRecipe> recipes) throws Exception {
        RecipeMap<?> map = allocate(RecipeMap.class);
        RecipeMapBackend backend = allocate(RecipeMapBackend.class);
        set(RecipeMapBackend.class, backend, "recipesByCategory", Collections.singletonMap(null, recipes));
        set(RecipeMap.class, map, "backend", backend);
        set(RecipeMap.class, map, "unlocalizedName", "web_fluid_fixture");
        RecipeMap.ALL_RECIPE_MAPS.put(map.unlocalizedName, map);
        GregTechRecipes.register();
        WebRecipes.start();
        for (int i = 0; i < 100; i++) WebRecipes.tick();
    }

    private static GTRecipe recipe(ItemStack[] items, FluidStack[] fluids) throws Exception {
        GTRecipe recipe = allocate(GTRecipe.class);
        recipe.mInputs = new ItemStack[0];
        recipe.mOutputs = items;
        recipe.mFluidInputs = new FluidStack[0];
        recipe.mFluidOutputs = fluids;
        recipe.mDuration = 20;
        recipe.mEUt = 120;
        return recipe;
    }

    private static FluidStack fluid(String name, int amount) {
        Fluid fluid = new Fluid("web_fluid_" + name + "_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        return new FluidStack(fluid, amount);
    }

    private static ItemStack item() throws Exception {
        Item item = new Item().setUnlocalizedName("web_fluid_item");
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 31990, "web_fluid_fixture:product_" + UUID.randomUUID(), item);
        return new ItemStack(item);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field.get(null), type));
    }

    private static void set(Class<?> type, Object instance, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(instance, value);
    }
}
