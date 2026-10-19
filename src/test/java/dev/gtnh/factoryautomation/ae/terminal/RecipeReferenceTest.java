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
import gregtech.api.recipe.RecipeMetadataKey;
import gregtech.api.recipe.metadata.RecipeMetadataStorage;
import gregtech.api.recipe.metadata.SimpleRecipeMetadataKey;
import gregtech.api.util.GTRecipe;

public class RecipeReferenceTest {

    private static final RecipeMetadataKey<Object> EXTRA_RULE = SimpleRecipeMetadataKey
        .create(Object.class, "factory_terminal_duplicate_rule_test");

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
    public void onlyTheServerRegistrySuppliesRecipesAndInactiveOrExpiredEntriesAreRejected() throws Exception {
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
            assertSame(raw, RecipeReference.resolve(reference).nativeRecipe);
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

    @Test
    public void threeEquivalentRegistrationsResolveToTheSameMachineRecipe() throws Exception {
        GTRecipe one = recipe(), two = duplicate(one), three = duplicate(one);
        one.mInputs[0].stackSize = two.mInputs[0].stackSize = three.mInputs[0].stackSize = 0;
        one.mFluidInputs = two.mFluidInputs = three.mFluidInputs = new FluidStack[] {
            new FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER, 144) };
        three.mOutputChances = new int[] { 10000 }; // Equivalent to the native default chance.
        three.mHidden = true; // Display/provenance differences do not change processing.
        RecipeMap<?> map = map(one, two, three);
        RecipeMap<?> previous = RecipeMap.ALL_RECIPE_MAPS.put(map.unlocalizedName, map);
        try {
            for (GTRecipe duplicate : new GTRecipe[] { one, two, three }) {
                PatternRecipe resolved = RecipeReference.resolve(RecipeReference.of(map, duplicate));
                assertSame(one, resolved.nativeRecipe);
                assertSame(map, resolved.map);
                assertEquals(144, ((GTRecipe) resolved.nativeRecipe).mFluidInputs[0].amount);
                assertEquals(0, ((GTRecipe) resolved.nativeRecipe).mInputs[0].stackSize);
            }
        } finally {
            restoreMap(map, previous);
        }
    }

    @Test
    public void indistinguishableOpaqueMetadataAndDifferentProcessingFlagsRemainAmbiguous() throws Exception {
        GTRecipe one = recipe(), two = duplicate(one);
        RecipeMetadataStorage first = new RecipeMetadataStorage(), second = new RecipeMetadataStorage();
        first.store(EXTRA_RULE, new Object());
        second.store(EXTRA_RULE, new Object());
        field(GTRecipe.class, "metadataStorage").set(one, first);
        field(GTRecipe.class, "metadataStorage").set(two, second);
        RecipeMap<?> map = map(one, two);
        RecipeMap<?> previous = RecipeMap.ALL_RECIPE_MAPS.put(map.unlocalizedName, map);
        try {
            NBTTagCompound reference = RecipeReference.of(map, one);
            assertEquals(RecipeReference.fingerprint(one), RecipeReference.fingerprint(two));
            assertEquals(
                "recipe_ambiguous",
                assertThrows(PatternRecipe.Failure.class, () -> RecipeReference.resolve(reference)).code);
            second.store(EXTRA_RULE, first.getMetadata(EXTRA_RULE));
            assertSame(one, RecipeReference.resolve(reference).nativeRecipe);
            two.mNeedsEmptyOutput = true;
            assertEquals(
                "recipe_ambiguous",
                assertThrows(PatternRecipe.Failure.class, () -> RecipeReference.resolve(reference)).code);
        } finally {
            restoreMap(map, previous);
        }
    }

    @Test
    public void disabledAndFakeDuplicatesCannotBlockOrReplaceTheActiveServerRecipe() throws Exception {
        GTRecipe disabled = recipe(), fake = duplicate(disabled), active = duplicate(disabled);
        disabled.mEnabled = false;
        fake.mFakeRecipe = true;
        RecipeMap<?> map = map(disabled, fake, active);
        RecipeMap<?> previous = RecipeMap.ALL_RECIPE_MAPS.put(map.unlocalizedName, map);
        try {
            assertSame(active, RecipeReference.resolve(RecipeReference.of(map, active)).nativeRecipe);
        } finally {
            restoreMap(map, previous);
        }
    }

    private static void restoreMap(RecipeMap<?> map, RecipeMap<?> previous) {
        if (previous == null) RecipeMap.ALL_RECIPE_MAPS.remove(map.unlocalizedName);
        else RecipeMap.ALL_RECIPE_MAPS.put(map.unlocalizedName, previous);
    }

    private static GTRecipe duplicate(GTRecipe original) throws Exception {
        GTRecipe copy = recipe();
        copy.mInputs = Arrays.stream(original.mInputs)
            .map(ItemStack::copy)
            .toArray(ItemStack[]::new);
        copy.mOutputs = Arrays.stream(original.mOutputs)
            .map(ItemStack::copy)
            .toArray(ItemStack[]::new);
        return copy;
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
