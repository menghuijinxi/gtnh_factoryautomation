package dev.gtnh.factoryautomation.ae.terminal;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import dev.gtnh.factoryautomation.ae.pattern.PatternRecipe;
import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMapBackend;
import gregtech.api.util.GTRecipe;

public class RecipeReferenceTest {

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @AfterClass
    public static void restore() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    @Test
    public void fingerprintUsesRegistryNamesCanonicalNbtAndAllMachineConditions() throws Exception {
        GTRecipe recipe = recipe();
        NBTTagCompound one = new NBTTagCompound();
        one.setString("z", "last");
        one.setString("a", "first");
        recipe.mInputs[0].setTagCompound(one);
        String original = RecipeReference.fingerprint(recipe);
        NBTTagCompound reordered = new NBTTagCompound();
        reordered.setString("a", "first");
        reordered.setString("z", "last");
        recipe.mInputs[0].setTagCompound(reordered);
        assertEquals(original, RecipeReference.fingerprint(recipe));
        recipe.mEUt++;
        assertNotEquals(original, RecipeReference.fingerprint(recipe));
        recipe.mEUt--;
        recipe.mDuration++;
        assertNotEquals(original, RecipeReference.fingerprint(recipe));
        recipe.mDuration--;
        recipe.mSpecialValue++;
        assertNotEquals(original, RecipeReference.fingerprint(recipe));
        recipe.mSpecialValue--;
        recipe.mInputChances = new int[] { 5000 };
        assertNotEquals(original, RecipeReference.fingerprint(recipe));
        recipe.mInputChances = null;
        recipe.isNBTSensitive = true;
        assertNotEquals(original, RecipeReference.fingerprint(recipe));
        recipe.isNBTSensitive = false;
        recipe.mInputs[0].getTagCompound()
            .setString("a", "changed");
        assertNotEquals(original, RecipeReference.fingerprint(recipe));
    }

    @Test
    public void onlyTheServerRegistrySuppliesRecipesAndAmbiguousEntriesAreRejected() throws Exception {
        GTRecipe raw = recipe();
        RecipeMap<?> map = map(raw);
        String id = map.unlocalizedName;
        RecipeMap<?> previous = RecipeMap.ALL_RECIPE_MAPS.put(id, map);
        try {
            NBTTagCompound reference = RecipeReference.of(map, raw);
            reference.setInteger("eut", 1); // A client hint never changes the native machine condition.
            PatternRecipe resolved = RecipeReference.resolve(reference);
            assertSame(raw, resolved.nativeRecipe);
            assertSame(map, resolved.map);
            RecipeMap.ALL_RECIPE_MAPS.put(id, map(raw, raw));
            assertEquals(
                "recipe_ambiguous",
                assertThrows(PatternRecipe.Failure.class, () -> RecipeReference.resolve(reference)).code);
            RecipeMap.ALL_RECIPE_MAPS.put(id, map);
            raw.mEnabled = false;
            assertEquals(
                "unsupported_auto_recipe",
                assertThrows(PatternRecipe.Failure.class, () -> RecipeReference.resolve(reference)).code);
            raw.mEnabled = true;
            raw.mOutputs[0].stackSize++;
            assertEquals(
                "recipe_expired",
                assertThrows(PatternRecipe.Failure.class, () -> RecipeReference.resolve(reference)).code);
            reference.setString("map", "unregistered-map");
            assertEquals(
                "recipe_expired",
                assertThrows(PatternRecipe.Failure.class, () -> RecipeReference.resolve(reference)).code);
        } finally {
            if (previous == null) RecipeMap.ALL_RECIPE_MAPS.remove(id);
            else RecipeMap.ALL_RECIPE_MAPS.put(id, previous);
        }
    }

    private static GTRecipe recipe() throws Exception {
        GTRecipe raw = allocate(GTRecipe.class);
        raw.mInputs = new ItemStack[] { ToolBagTestItems.ordinary(2) };
        raw.mOutputs = new ItemStack[] { ToolBagTestItems.ordinary(1) };
        raw.mFluidInputs = new FluidStack[0];
        raw.mFluidOutputs = new FluidStack[0];
        raw.mEnabled = true;
        raw.mEUt = 128;
        raw.mDuration = 80;
        field(GTRecipe.class, "metadataStorage")
            .set(raw, gregtech.api.recipe.metadata.EmptyRecipeMetadataStorage.INSTANCE);
        return raw;
    }

    private static RecipeMap<?> map(GTRecipe... recipes) throws Exception {
        RecipeMap<?> map = allocate(RecipeMap.class);
        RecipeMapBackend backend = allocate(RecipeMapBackend.class);
        field(RecipeMap.class, "unlocalizedName").set(map, "factory_terminal_test");
        field(RecipeMap.class, "backend").set(map, backend);
        field(RecipeMapBackend.class, "recipesByCategory")
            .set(backend, Collections.singletonMap(null, Arrays.asList(recipes)));
        return map;
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field value = type.getDeclaredField(name);
        value.setAccessible(true);
        return value;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field(unsafe, "theUnsafe").get(null), type));
    }
}
