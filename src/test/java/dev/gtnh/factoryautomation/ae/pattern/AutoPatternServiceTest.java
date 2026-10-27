package dev.gtnh.factoryautomation.ae.pattern;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.ShapedRecipes;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.config.SecurityPermissions;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.util.IInterfaceViewable;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import gregtech.api.util.GTRecipe;

public class AutoPatternServiceTest {

    @BeforeClass
    public static void nativeFixtures() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @AfterClass
    public static void restoreFixtures() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    @Test
    public void narrowWorkbenchShapesPreserveEmptyColumnsInsteadOfShiftingIngredients() throws Exception {
        ItemStack input = ToolBagTestItems.ordinary(1), result = ToolBagTestItems.ordinary(4);
        PatternRecipe recipe = PatternRecipe
            .of(new ShapedRecipes(2, 2, new ItemStack[] { input, input, input, null }, result), "", result);
        recipe.prepare(Collections.emptyList());
        assertNotNull(recipe.grid[0]);
        assertNotNull(recipe.grid[1]);
        assertNull(recipe.grid[2]);
        assertNotNull(recipe.grid[3]);
        assertNull(recipe.grid[4]);
        assertNull(recipe.grid[5]);
        assertEquals(4, recipe.outputs[0].getStackSize());
    }

    @Test
    public void machinePatternsExcludeCatalystsAndProbabilisticByproducts() throws Exception {
        Item item = ToolBagTestItems.register(new Item().setHasSubtypes(true));
        ItemStack circuit = new ItemStack(item, 0, 24), mold = new ItemStack(item, 0, 25),
            material = new ItemStack(item, 8, 1);
        ItemStack output = new ItemStack(item, 2, 2), byproduct = new ItemStack(item, 1, 3);
        GTRecipe nativeRecipe = nativeRecipe(
            new ItemStack[] { material, circuit, mold },
            new ItemStack[] { output, byproduct },
            new int[] { 10000, 1000 });
        PatternRecipe recipe = machine(nativeRecipe, output);
        recipe.prepare(Collections.emptyList());
        assertEquals(2, recipe.catalysts.size());
        assertEquals(1, recipe.inputs.length);
        assertEquals(8, recipe.inputs[0].getStackSize());
        assertEquals(1, recipe.outputs.length);
        assertEquals(2, recipe.outputs[0].getStackSize());
        assertEquals(0, circuit.stackSize);
        assertFalse(PatternTargets.catalystsMatch(nativeRecipe, Arrays.asList(new ItemStack(item, 1, 23), mold)));
        assertFalse(PatternTargets.catalystsMatch(nativeRecipe, Collections.singletonList(circuit)));
        assertTrue(PatternTargets.catalystsMatch(nativeRecipe, Arrays.asList(circuit, mold)));
        try {
            machine(nativeRecipe, byproduct).prepare(Collections.emptyList());
            fail();
        } catch (PatternRecipe.Failure failure) {
            assertEquals("random_recipe_output", failure.code);
        }
    }

    @Test
    public void selectsStoredOreAlternativesWithoutModifyingTheNativeRecipe() throws Exception {
        ItemStack absent = ToolBagTestItems.ordinary(1), available = ToolBagTestItems.ordinary(1),
            output = ToolBagTestItems.ordinary(1);
        net.minecraftforge.oredict.ShapelessOreRecipe raw = new net.minecraftforge.oredict.ShapelessOreRecipe(
            output,
            absent);
        raw.getInput()
            .set(0, Arrays.asList(absent, available));
        PatternRecipe recipe = PatternRecipe.of(raw, "", output);
        recipe.prepare(
            Collections.singletonList(
                AEItemStack.create(available)
                    .setStackSize(100)));
        assertTrue(PatternRecipe.same(recipe.grid[0], available));
        assertEquals(1, available.stackSize);
        assertEquals(1, absent.stackSize);
    }

    @Test
    public void fluidInputsKeepTheirNativeTypeAndOnlyGuaranteedFluidOutputsAreEncoded() throws Exception {
        ItemStack material = ToolBagTestItems.ordinary(1), output = ToolBagTestItems.ordinary(1);
        GTRecipe raw = nativeRecipe(new ItemStack[] { material }, new ItemStack[] { output }, new int[] { 10000 });
        raw.mFluidInputs = new net.minecraftforge.fluids.FluidStack[] {
            new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER, 144) };
        raw.mFluidOutputs = new net.minecraftforge.fluids.FluidStack[] {
            new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER, 72),
            new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.LAVA, 24) };
        raw.mFluidOutputChances = new int[] { 10000, 1000 };
        PatternRecipe recipe = machine(raw, output);
        recipe.prepare(Collections.emptyList());
        assertEquals(2, recipe.inputs.length);
        assertTrue(recipe.inputs[1] instanceof appeng.api.storage.data.IAEFluidStack);
        assertEquals(144, recipe.inputs[1].getStackSize());
        assertEquals(2, recipe.outputs.length);
        assertTrue(recipe.outputs[1] instanceof appeng.api.storage.data.IAEFluidStack);
        assertEquals(72, recipe.outputs[1].getStackSize());
    }

    @Test
    public void requestsWithoutEitherOutputGoalAreRejectedBeforeMachineMatchingOrPayment() throws Exception {
        GTRecipe raw = nativeRecipe(new ItemStack[0], new ItemStack[0], new int[0]);
        raw.mFluidOutputs = new net.minecraftforge.fluids.FluidStack[] {
            new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER, 144) };
        try {
            PatternRecipe.of(raw, "", null);
            fail("A recipe request must identify an item or fluid goal");
        } catch (PatternRecipe.Failure failure) {
            assertEquals("unsupported_auto_recipe", failure.code);
        }
    }

    @Test
    public void itemToFluidRecipeEncodesNativePatternAndInstallsItOnlyOnce() throws Exception {
        ItemStack material = ToolBagTestItems.ordinary(1), mold = ToolBagTestItems.ordinary(0);
        FluidStack output = new FluidStack(FluidRegistry.WATER, 144);
        GTRecipe raw = nativeRecipe(new ItemStack[] { material, mold }, new ItemStack[0], new int[0]);
        raw.mEnabled = true;
        raw.mFluidOutputs = new FluidStack[] { output };
        PatternRecipe recipe = registered(raw, null, output);
        output.amount = 288;
        assertEquals(144, recipe.fluidGoal.amount);
        output.amount = 144;
        recipe.prepare(Collections.emptyList());
        assertNull(recipe.goal);
        assertEquals(1, recipe.catalysts.size());
        assertEquals(1, recipe.inputs.length);
        assertEquals(1, recipe.outputs.length);
        assertTrue(recipe.outputs[0] instanceof IAEFluidStack);
        assertEquals(144, recipe.outputs[0].getStackSize());
        ItemStack encoded = encodeNative(recipe);
        InventoryBasic inventory = new InventoryBasic("fluid patterns", false, 1);
        Payment payment = new Payment(2);
        assertFalse(
            AutoPatternService
                .installPrepared(Collections.singletonList(target(inventory)), encoded, payment).existing);
        assertTrue(
            AutoPatternService
                .installPrepared(Collections.singletonList(target(inventory)), encoded, payment).existing);
        assertEquals(1, payment.blanks);
        assertTrue(AutoPatternService.samePattern(encoded, inventory.getStackInSlot(0)));
    }

    @Test
    public void fluidGoalIsFirstEvenWhenRecipeAlsoHasItemsAndOtherFluids() throws Exception {
        ItemStack material = ToolBagTestItems.ordinary(2), byproduct = ToolBagTestItems.ordinary(3);
        FluidStack first = new FluidStack(FluidRegistry.WATER, 500), goal = new FluidStack(FluidRegistry.LAVA, 144);
        GTRecipe raw = nativeRecipe(new ItemStack[] { material }, new ItemStack[] { byproduct }, new int[] { 10000 });
        raw.mEnabled = true;
        raw.mFluidOutputs = new FluidStack[] { first, goal, new FluidStack(FluidRegistry.WATER, 24) };
        raw.mFluidOutputChances = new int[] { 10000, 10000, 1000 };
        PatternRecipe recipe = registered(raw, null, goal);
        recipe.prepare(Collections.emptyList());
        assertEquals(3, recipe.outputs.length);
        assertTrue(recipe.isGoal(recipe.outputs[0]));
        assertEquals(144, recipe.outputs[0].getStackSize());
        assertFalse(recipe.isGoal(recipe.outputs[1]));
        assertFalse(recipe.isGoal(AEFluidStack.create(first)));
        assertFalse(recipe.isGoal(null));
        encodeNative(recipe);
    }

    @Test
    public void recipesWithOnlyFluidInputsAndOutputsUseNativeFluidStacks() throws Exception {
        GTRecipe raw = nativeRecipe(new ItemStack[0], new ItemStack[0], new int[0]);
        raw.mEnabled = true;
        raw.mFluidInputs = new FluidStack[] { new FluidStack(FluidRegistry.WATER, 1000) };
        raw.mFluidOutputs = new FluidStack[] { new FluidStack(FluidRegistry.LAVA, 250) };
        PatternRecipe recipe = registered(raw, null, raw.mFluidOutputs[0]);
        recipe.prepare(Collections.emptyList());
        assertEquals(1, recipe.inputs.length);
        assertTrue(recipe.inputs[0] instanceof IAEFluidStack);
        assertEquals(1000, recipe.inputs[0].getStackSize());
        assertEquals(250, recipe.outputs[0].getStackSize());
        encodeNative(recipe);
    }

    @Test
    public void randomMissingAndWrongNbtFluidGoalsCannotBecomeCompletionConditions() throws Exception {
        ItemStack material = ToolBagTestItems.ordinary(1), itemGoal = ToolBagTestItems.ordinary(1);
        GTRecipe raw = nativeRecipe(new ItemStack[] { material }, new ItemStack[] { itemGoal }, new int[] { 10000 });
        raw.mEnabled = true;
        FluidStack random = new FluidStack(FluidRegistry.LAVA, 144),
            guaranteed = new FluidStack(FluidRegistry.WATER, 72);
        raw.mFluidOutputs = new FluidStack[] { guaranteed, random };
        raw.mFluidOutputChances = new int[] { 10000, 1000 };
        PatternRecipe recipe = registered(raw, null, random);
        failure("random_recipe_output", () -> recipe.prepare(Collections.emptyList()));
        FluidStack differentTag = guaranteed.copy();
        differentTag.tag = new NBTTagCompound();
        differentTag.tag.setString("variant", "other");
        PatternRecipe tagged = registered(raw, null, differentTag);
        failure("random_recipe_output", () -> tagged.prepare(Collections.emptyList()));
        assertFalse(tagged.isGoal(AEFluidStack.create(guaranteed)));
        PatternRecipe items = registered(raw, itemGoal, null);
        items.prepare(Collections.emptyList());
        assertEquals(2, items.outputs.length);
        assertTrue(items.isGoal(items.outputs[0]));
        encodeNative(items);
    }

    @Test
    public void fluidGoalRequiresOneValidGoalAndARegisteredEnabledMachineRecipe() throws Exception {
        ItemStack input = ToolBagTestItems.ordinary(1), output = ToolBagTestItems.ordinary(1);
        FluidStack fluid = new FluidStack(FluidRegistry.WATER, 144);
        assertEquals(
            "unsupported_auto_recipe",
            assertThrows(
                PatternRecipe.Failure.class,
                () -> PatternRecipe
                    .of(new ShapedRecipes(1, 1, new ItemStack[] { input }, output), "", null, fluid)).code);
        assertEquals(
            "unsupported_auto_recipe",
            assertThrows(PatternRecipe.Failure.class, () -> PatternRecipe.of(null, "", output, fluid)).code);
        assertEquals(
            "unsupported_auto_recipe",
            assertThrows(
                PatternRecipe.Failure.class,
                () -> PatternRecipe.of(null, "", null, new FluidStack(FluidRegistry.WATER, 0))).code);
        GTRecipe raw = nativeRecipe(new ItemStack[] { input }, new ItemStack[0], new int[0]);
        assertEquals(
            "unsupported_auto_recipe",
            assertThrows(PatternRecipe.Failure.class, () -> registered(raw, null, fluid)).code);
        raw.mEnabled = true;
        raw.mFakeRecipe = true;
        assertEquals(
            "unsupported_auto_recipe",
            assertThrows(PatternRecipe.Failure.class, () -> registered(raw, null, fluid)).code);
        raw.mFakeRecipe = false;
        assertEquals(
            "recipe_expired",
            assertThrows(
                PatternRecipe.Failure.class,
                () -> PatternRecipe.of(raw, "missing_fluid_goal_map", null, fluid)).code);
    }

    @Test
    public void multiplierScalesTheEncodedPatternAndKeepsCatalystsUnchanged() throws Exception {
        ItemStack material = ToolBagTestItems.ordinary(2), mold = ToolBagTestItems.ordinary(0),
            byproduct = ToolBagTestItems.ordinary(3);
        GTRecipe raw = nativeRecipe(
            new ItemStack[] { material, mold },
            new ItemStack[] { byproduct },
            new int[] { 10000 });
        raw.mEnabled = true;
        raw.mFluidInputs = new FluidStack[] { new FluidStack(FluidRegistry.WATER, 1000) };
        FluidStack goal = new FluidStack(FluidRegistry.LAVA, 144);
        raw.mFluidOutputs = new FluidStack[] { goal, new FluidStack(FluidRegistry.WATER, 500) };
        PatternRecipe recipe = registered(raw, null, goal).withMultiplier(3);
        recipe.prepare(Collections.emptyList());
        assertEquals(6, recipe.inputs[0].getStackSize());
        assertEquals(3000, recipe.inputs[1].getStackSize());
        assertEquals(432, recipe.outputs[0].getStackSize());
        assertEquals(9, recipe.outputs[1].getStackSize());
        assertEquals(1500, recipe.outputs[2].getStackSize());
        assertEquals(1, recipe.catalysts.size());
        assertEquals(0, mold.stackSize);
        assertEquals(2, material.stackSize);
        assertEquals(144, goal.amount);
        InventoryBasic inventory = new InventoryBasic("scaled patterns", false, 2);
        Payment payment = new Payment(3);
        ItemStack encoded = encodeNative(recipe);
        assertFalse(
            AutoPatternService
                .installPrepared(Collections.singletonList(target(inventory)), encoded, payment).existing);
        assertTrue(
            AutoPatternService
                .installPrepared(Collections.singletonList(target(inventory)), encoded, payment).existing);
        recipe.withMultiplier(6)
            .prepare(Collections.emptyList());
        assertFalse(
            AutoPatternService
                .installPrepared(Collections.singletonList(target(inventory)), encodeNative(recipe), payment).existing);
        assertEquals(1, payment.blanks);
    }

    @Test
    public void multiplierScalesEveryGuaranteedOutputStack() throws Exception {
        ItemStack material = ToolBagTestItems.ordinary(2), product = ToolBagTestItems.ordinary(2);
        GTRecipe raw = nativeRecipe(
            new ItemStack[] { material },
            new ItemStack[] { product, product.copy() },
            new int[] { 10000, 10000 });
        raw.mEnabled = true;
        PatternRecipe recipe = registered(raw, product, null).withMultiplier(2);
        recipe.prepare(Collections.emptyList());
        assertEquals(4, recipe.inputs[0].getStackSize());
        assertEquals(
            8,
            java.util.Arrays.stream(recipe.outputs)
                .filter(recipe::isGoal)
                .mapToLong(IAEStack::getStackSize)
                .sum());
    }

    @Test
    public void invalidMultipliersAndOverflowFailBeforeEncoding() throws Exception {
        ItemStack material = ToolBagTestItems.ordinary(3), product = ToolBagTestItems.ordinary(2);
        GTRecipe raw = nativeRecipe(new ItemStack[] { material }, new ItemStack[] { product }, new int[] { 10000 });
        raw.mEnabled = true;
        PatternRecipe recipe = registered(raw, product, null).withMultiplier(1);
        recipe.prepare(Collections.emptyList());
        assertEquals(3, recipe.inputs[0].getStackSize());
        assertEquals(2, recipe.outputs[0].getStackSize());
        recipe.withMultiplier(Long.MAX_VALUE);
        failure("pattern_amount_overflow", () -> recipe.prepare(Collections.emptyList()));
        failure("invalid_pattern_multiplier", () -> recipe.withMultiplier(0));
        failure("invalid_pattern_multiplier", () -> recipe.withMultiplier(-1));
        PatternRecipe workbench = PatternRecipe
            .of(new ShapedRecipes(1, 1, new ItemStack[] { material }, product), "", product);
        workbench.withMultiplier(1);
        failure("pattern_amount_processing_only", () -> workbench.withMultiplier(2));
    }

    @Test
    public void multiplierPreservesLongPrecisionThroughNativeEncoding() throws Exception {
        ItemStack material = ToolBagTestItems.ordinary(1), product = ToolBagTestItems.ordinary(1);
        GTRecipe raw = nativeRecipe(new ItemStack[] { material }, new ItemStack[] { product }, new int[] { 10000 });
        raw.mEnabled = true;
        PatternRecipe recipe = registered(raw, product, null).withMultiplier(9007199254740993L);
        recipe.prepare(Collections.emptyList());
        assertEquals(9007199254740993L, recipe.inputs[0].getStackSize());
        assertEquals(9007199254740993L, recipe.outputs[0].getStackSize());
        encodeNative(recipe);
    }

    @Test
    public void editedTerminalDraftKeepsGhostAmountsFluidsCatalystsAndNativeFlags() throws Exception {
        ItemStack material = ToolBagTestItems.ordinary(2), catalyst = ToolBagTestItems.ordinary(0),
            output = ToolBagTestItems.ordinary(1);
        GTRecipe raw = nativeRecipe(
            new ItemStack[] { material, catalyst },
            new ItemStack[] { output },
            new int[] { 10000 });
        PatternRecipe recipe = machine(raw, output);
        IAEStack<?> input = AEItemStack.create(material)
            .setStackSize(7);
        IAEStack<?> fluid = AEFluidStack.create(new FluidStack(FluidRegistry.WATER, 1000));
        IAEStack<?> product = AEItemStack.create(output)
            .setStackSize(3);
        recipe.withDraft(new IAEStack<?>[] { null, input, fluid }, new IAEStack<?>[] { product, null })
            .withMultiplier(4);
        input.setStackSize(99);
        product.setStackSize(99);
        recipe.substitute = true;
        recipe.beSubstitute = false;
        recipe.terminalReference = new NBTTagCompound();
        recipe.terminalReference.setString("map", "fixture-machine");
        recipe.prepare(Collections.emptyList());
        assertEquals(2, recipe.inputs.length);
        assertEquals(28, recipe.inputs[0].getStackSize());
        assertEquals(4000, recipe.inputs[1].getStackSize());
        assertEquals(12, recipe.outputs[0].getStackSize());
        assertEquals(1, recipe.catalysts.size());
        assertEquals(2, raw.mInputs[0].stackSize);
        ItemStack encoded = encodeNative(recipe);
        assertTrue(
            encoded.getTagCompound()
                .getBoolean("substitute"));
        assertFalse(
            encoded.getTagCompound()
                .getBoolean("beSubstitute"));
        assertEquals(
            recipe.terminalReference,
            encoded.getTagCompound()
                .getCompoundTag("faRecipe"));
        ItemStack withoutOrigin = encoded.copy();
        withoutOrigin.getTagCompound()
            .removeTag("faRecipe");
        assertTrue(
            "Origin hints must not charge for a duplicate native pattern",
            AutoPatternService.samePattern(encoded, withoutOrigin));
    }

    @Test
    public void terminalDraftCanOmitBucketOutputAndSendOnlyFluid() throws Exception {
        ItemStack filledBucket = ToolBagTestItems.ordinary(1), bucket = ToolBagTestItems.ordinary(1);
        FluidStack fluid = new FluidStack(FluidRegistry.WATER, 1000);
        GTRecipe raw = nativeRecipe(new ItemStack[] { filledBucket }, new ItemStack[] { bucket }, new int[] { 10000 });
        raw.mEnabled = true;
        raw.mFluidOutputs = new FluidStack[] { fluid };
        PatternRecipe recipe = registered(raw, bucket, null)
            .withDraft(
                new IAEStack<?>[] { AEItemStack.create(filledBucket) },
                new IAEStack<?>[] { null, AEFluidStack.create(fluid), null })
            .withMultiplier(64);
        recipe.terminalReference = new NBTTagCompound();
        recipe.terminalReference.setString("recipe", "bucket-draining-origin");
        recipe.prepare(Collections.emptyList());
        assertEquals(64, recipe.inputs[0].getStackSize());
        assertEquals(1, recipe.outputs.length);
        assertTrue(recipe.outputs[0] instanceof IAEFluidStack);
        assertEquals(64000, recipe.outputs[0].getStackSize());
        assertFalse(recipe.isGoal(recipe.outputs[0]));
        ItemStack encoded = encodeNative(recipe);
        assertEquals(
            recipe.terminalReference,
            encoded.getTagCompound()
                .getCompoundTag("faRecipe"));
        InventoryBasic inventory = new InventoryBasic("fluid-only bucket pattern", false, 1);
        Payment payment = new Payment(2);
        assertFalse(
            AutoPatternService
                .installPrepared(Collections.singletonList(target(inventory)), encoded, payment).existing);
        assertTrue(
            AutoPatternService
                .installPrepared(Collections.singletonList(target(inventory)), encoded, payment).existing);
        assertEquals(1, payment.blanks);
        appeng.api.networking.crafting.ICraftingPatternDetails details = ((ICraftingPatternItem) inventory
            .getStackInSlot(0)
            .getItem()).getPatternForItem(inventory.getStackInSlot(0), null);
        assertEquals(1, details.getAEOutputs().length);
        assertTrue(details.getAEOutputs()[0] instanceof IAEFluidStack);
        assertEquals(64000, details.getAEOutputs()[0].getStackSize());
        assertEquals(1, raw.mOutputs.length);
        assertEquals(1, bucket.stackSize);
    }

    @Test
    public void terminalDraftCanRemoveSelectedItemOrFluidAndKeepAnotherGuaranteedOutput() throws Exception {
        ItemStack input = ToolBagTestItems.ordinary(1), selected = ToolBagTestItems.ordinary(1),
            other = ToolBagTestItems.ordinary(2);
        FluidStack selectedFluid = new FluidStack(FluidRegistry.WATER, 1000),
            otherFluid = new FluidStack(FluidRegistry.LAVA, 144);
        GTRecipe raw = nativeRecipe(
            new ItemStack[] { input },
            new ItemStack[] { selected, other },
            new int[] { 10000, 10000 });
        raw.mEnabled = true;
        raw.mFluidOutputs = new FluidStack[] { selectedFluid, otherFluid };
        for (boolean fluidGoal : new boolean[] { false, true }) for (IAEStack<?> retained : new IAEStack<?>[] {
            AEItemStack.create(other), AEFluidStack.create(otherFluid) }) {
                PatternRecipe recipe = registered(raw, fluidGoal ? null : selected, fluidGoal ? selectedFluid : null)
                    .withDraft(new IAEStack<?>[] { AEItemStack.create(input) }, new IAEStack<?>[] { retained });
                recipe.prepare(Collections.emptyList());
                assertEquals(1, recipe.outputs.length);
                assertFalse(recipe.isGoal(recipe.outputs[0]));
                encodeNative(recipe);
            }
    }

    @Test
    public void terminalDraftCannotSendAnEmptyRecipeOrOnlyUnrelatedOutputs() throws Exception {
        ItemStack input = ToolBagTestItems.ordinary(1), output = ToolBagTestItems.ordinary(1),
            other = ToolBagTestItems.ordinary(1);
        GTRecipe raw = nativeRecipe(new ItemStack[] { input }, new ItemStack[] { output }, new int[] { 10000 });
        PatternRecipe missing = machine(raw, output).withDraft(
            new IAEStack<?>[] { AEItemStack.create(input) },
            new IAEStack<?>[] { AEItemStack.create(other) });
        failure("recipe_output_changed", () -> missing.prepare(Collections.emptyList()));
        PatternRecipe empty = machine(raw, output)
            .withDraft(new IAEStack<?>[0], new IAEStack<?>[] { AEItemStack.create(output) });
        failure("recipe_output_changed", () -> empty.prepare(Collections.emptyList()));
        PatternRecipe noOutputs = machine(raw, output)
            .withDraft(new IAEStack<?>[] { AEItemStack.create(input) }, new IAEStack<?>[] { null });
        failure("recipe_output_changed", () -> noOutputs.prepare(Collections.emptyList()));
    }

    @Test
    public void terminalDraftCannotReplaceGuaranteedOutputWithProbabilisticOrDifferentTaggedOutput() throws Exception {
        ItemStack input = ToolBagTestItems.ordinary(1), output = ToolBagTestItems.ordinary(1),
            chance = ToolBagTestItems.ordinary(1);
        output.setTagCompound(new NBTTagCompound());
        output.getTagCompound()
            .setString("variant", "original");
        FluidStack fluid = new FluidStack(FluidRegistry.WATER, 1000);
        fluid.tag = new NBTTagCompound();
        fluid.tag.setString("variant", "original");
        GTRecipe raw = nativeRecipe(
            new ItemStack[] { input },
            new ItemStack[] { output, chance },
            new int[] { 10000, 1000 });
        raw.mFluidOutputs = new FluidStack[] { fluid, new FluidStack(FluidRegistry.LAVA, 144) };
        raw.mFluidOutputChances = new int[] { 10000, 1000 };
        ItemStack changedItem = output.copy();
        changedItem.getTagCompound()
            .setString("variant", "changed");
        FluidStack changedFluid = fluid.copy();
        changedFluid.tag.setString("variant", "changed");
        for (IAEStack<?> invalid : new IAEStack<?>[] { AEItemStack.create(chance),
            AEFluidStack.create(raw.mFluidOutputs[1]), AEItemStack.create(changedItem),
            AEFluidStack.create(changedFluid) }) {
            PatternRecipe recipe = machine(raw, output)
                .withDraft(new IAEStack<?>[] { AEItemStack.create(input) }, new IAEStack<?>[] { invalid });
            failure("recipe_output_changed", () -> recipe.prepare(Collections.emptyList()));
        }
    }

    static ItemStack encodeNative(PatternRecipe recipe) throws Exception {
        // Only bootstrap definitions; terminal encoding, NBT and pattern decoding are the pinned AE implementation.
        java.util.Map<String, ItemStack> definitions = appeng.core.Api.ITEM_DEFINITIONS;
        java.util.Map<String, ItemStack> previous = new java.util.HashMap<>(definitions);
        try {
            Item item = allocate(appeng.items.misc.ItemEncodedUltimatePattern.class);
            java.lang.reflect.Field delegate = Item.class.getDeclaredField("delegate");
            delegate.setAccessible(true);
            delegate.set(item, new cpw.mods.fml.common.registry.RegistryDelegate.Delegate<Item>(item, Item.class));
            ItemStack encoded = new ItemStack(ToolBagTestItems.register(item.setMaxStackSize(64)));
            definitions.put("encodedPattern", encoded);
            definitions.put("encodedUltimatePattern", encoded);
            definitions.put("blankPattern", ToolBagTestItems.ordinary(1));
            ItemStack result = AutoPatternService.encode(recipe, null, "fluid recipe test");
            appeng.api.networking.crafting.ICraftingPatternDetails details = ((ICraftingPatternItem) result.getItem())
                .getPatternForItem(result, null);
            assertNotNull(details);
            assertFalse(details.isCraftable());
            assertEquals(recipe.inputs.length, details.getCondensedAEInputs().length);
            assertEquals(recipe.outputs.length, details.getCondensedAEOutputs().length);
            assertEquals(recipe.outputs[0], details.getAEOutputs()[0]);
            assertEquals(recipe.outputs[0].getStackSize(), details.getAEOutputs()[0].getStackSize());
            return result;
        } finally {
            definitions.clear();
            definitions.putAll(previous);
        }
    }

    static PatternRecipe registered(GTRecipe raw, ItemStack goal, FluidStack fluidGoal) throws Exception {
        gregtech.api.recipe.RecipeMap<?> map = allocate(gregtech.api.recipe.RecipeMap.class);
        gregtech.api.recipe.RecipeMapBackend backend = allocate(gregtech.api.recipe.RecipeMapBackend.class);
        java.lang.reflect.Field field = gregtech.api.recipe.RecipeMapBackend.class
            .getDeclaredField("recipesByCategory");
        field.setAccessible(true);
        field.set(backend, Collections.singletonMap(null, Collections.singletonList(raw)));
        field = gregtech.api.recipe.RecipeMap.class.getDeclaredField("backend");
        field.setAccessible(true);
        field.set(map, backend);
        String id = "auto_pattern_fluid_test";
        gregtech.api.recipe.RecipeMap<?> previous = gregtech.api.recipe.RecipeMap.ALL_RECIPE_MAPS.put(id, map);
        try {
            return PatternRecipe.of(raw, id, goal, fluidGoal);
        } finally {
            if (previous == null) gregtech.api.recipe.RecipeMap.ALL_RECIPE_MAPS.remove(id);
            else gregtech.api.recipe.RecipeMap.ALL_RECIPE_MAPS.put(id, previous);
        }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        java.lang.reflect.Field field = Class.forName("sun.misc.Unsafe")
            .getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(
            field.getType()
                .getMethod("allocateInstance", Class.class)
                .invoke(field.get(null), type));
    }

    @Test
    public void successfulInstallationConsumesOneBlankAndRetriesReuseTheSameSlot() {
        ItemStack encoded = pattern();
        InventoryBasic inventory = new InventoryBasic("patterns", false, 3);
        PatternTargets.Target target = target(inventory);
        Payment payment = new Payment(2);
        AutoPatternService.Result result = AutoPatternService
            .installPrepared(Collections.singletonList(target), encoded, payment);
        assertEquals(0, result.slot);
        assertFalse(result.existing);
        assertEquals(1, payment.blanks);
        ItemStack installed = inventory.getStackInSlot(0);
        assertNotSame(encoded, installed);
        installed.getTagCompound()
            .setString("author", "other player");
        result = AutoPatternService.installPrepared(Collections.singletonList(target(inventory)), encoded, payment);
        assertTrue(result.existing);
        assertEquals(0, result.slot);
        assertEquals(1, payment.blanks);
    }

    @Test
    public void duplicateInAnotherFullInterfaceTakesPriorityOverCreatingAnotherPattern() {
        ItemStack encoded = pattern();
        InventoryBasic empty = new InventoryBasic("empty", false, 1), full = new InventoryBasic("full", false, 1);
        full.setInventorySlotContents(0, encoded.copy());
        Payment payment = new Payment(1);
        AutoPatternService.Result result = AutoPatternService
            .installPrepared(Arrays.asList(target(empty), target(full)), encoded, payment);
        assertTrue(result.existing);
        assertNull(empty.getStackInSlot(0));
        assertEquals(1, payment.blanks);
    }

    @Test
    public void fullInterfacesAndMissingBlanksDoNotOverwriteExistingPatterns() {
        ItemStack original = ToolBagTestItems.ordinary(1);
        InventoryBasic full = new InventoryBasic("full", false, 1);
        full.setInventorySlotContents(0, original);
        Payment payment = new Payment(2);
        failure(
            "pattern_interfaces_full",
            () -> AutoPatternService.installPrepared(Collections.singletonList(target(full)), pattern(), payment));
        assertSame(original, full.getStackInSlot(0));
        assertEquals(2, payment.blanks);
        InventoryBasic empty = new InventoryBasic("empty", false, 1);
        failure(
            "invalid_or_missing_pattern",
            () -> AutoPatternService
                .installPrepared(Collections.singletonList(target(empty)), pattern(), new Payment(0)));
        assertNull(empty.getStackInSlot(0));
    }

    @Test
    public void silentWriteRejectionReturnsThePaidBlankAndAllowsRetry() {
        InventoryBasic rejecting = new InventoryBasic("rejecting", false, 1) {

            @Override
            public void setInventorySlotContents(int slot, ItemStack stack) {}
        };
        Payment payment = new Payment(1);
        failure(
            "interface_write_failed",
            () -> AutoPatternService.installPrepared(Collections.singletonList(target(rejecting)), pattern(), payment));
        assertEquals(1, payment.blanks);
        assertNull(rejecting.getStackInSlot(0));
    }

    @Test
    public void changedSlotCannotBeOverwrittenAfterExtractionAndTheBlankIsReturned() {
        InventoryBasic inventory = new InventoryBasic("changed", false, 1);
        PatternTargets.Target target = target(inventory);
        ItemStack other = ToolBagTestItems.ordinary(1);
        Payment payment = new Payment(1) {

            @Override
            public boolean takeBlank() {
                inventory.setInventorySlotContents(0, other);
                return super.takeBlank();
            }
        };
        failure(
            "slot_changed",
            () -> AutoPatternService.installPrepared(Collections.singletonList(target), pattern(), payment));
        assertSame(other, inventory.getStackInSlot(0));
        assertEquals(1, payment.blanks);
    }

    @Test
    public void quantityChangesDoNotCountAsAnExistingPattern() {
        ItemStack a = pattern(), b = a.copy();
        b.getTagCompound()
            .getCompoundTag("in")
            .setInteger("count", 2);
        assertFalse(AutoPatternService.samePattern(a, b));
    }

    @Test
    public void concurrentIdenticalPatternIsPreservedWhenOurWriteNeverStarted() {
        InventoryBasic inventory = new InventoryBasic("changed", false, 1);
        PatternTargets.Target target = target(inventory);
        ItemStack encoded = pattern(), other = encoded.copy();
        Payment payment = new Payment(1) {

            @Override
            public boolean takeBlank() {
                inventory.setInventorySlotContents(0, other);
                return super.takeBlank();
            }
        };
        failure(
            "slot_changed",
            () -> AutoPatternService.installPrepared(Collections.singletonList(target), encoded, payment));
        assertSame(other, inventory.getStackInSlot(0));
        assertEquals(1, payment.blanks);
    }

    @Test
    public void missingAnyRequiredNetworkPermissionStopsBeforeReadingOrWritingStorage() throws Exception {
        for (SecurityPermissions denied : Arrays
            .asList(SecurityPermissions.BUILD, SecurityPermissions.EXTRACT, SecurityPermissions.INJECT)) {
            ISecurityGrid security = (ISecurityGrid) Proxy.newProxyInstance(
                ISecurityGrid.class.getClassLoader(),
                new Class<?>[] { ISecurityGrid.class },
                (proxy, method, args) -> {
                    if (method.getName()
                        .equals("hasPermission")) return args[1] != denied;
                    throw new AssertionError(method.getName());
                });
            IGrid grid = (IGrid) Proxy.newProxyInstance(
                IGrid.class.getClassLoader(),
                new Class<?>[] { IGrid.class },
                (proxy, method, args) -> {
                    if (method.getName()
                        .equals("getCache") && args[0] == ISecurityGrid.class) return security;
                    throw new AssertionError("Storage accessed before permissions were checked");
                });
            try {
                AutoPatternService.install(grid, null, null, null);
                fail();
            } catch (PatternRecipe.Failure failure) {
                assertEquals("forbidden", failure.code);
            }
        }
    }

    private static ItemStack pattern() {
        ItemStack pattern = ToolBagTestItems.ordinary(1);
        NBTTagCompound data = new NBTTagCompound(), input = new NBTTagCompound();
        input.setInteger("count", 1);
        data.setTag("in", input);
        data.setString("author", "player");
        pattern.setTagCompound(data);
        return pattern;
    }

    private static PatternTargets.Target target(IInventory inventory) {
        TileEntity tile = new TileEntity();
        IInterfaceViewable provider = (IInterfaceViewable) Proxy.newProxyInstance(
            IInterfaceViewable.class.getClassLoader(),
            new Class<?>[] { IInterfaceViewable.class },
            (proxy, method, args) -> switch (method.getName()) {
            case "getPatterns" -> inventory;
            case "numSlots" -> inventory.getSizeInventory();
            case "getTileEntity" -> tile;
            default -> throw new AssertionError(method.getName());
            });
        return new PatternTargets.Target(provider, tile, 120);
    }

    private static class Payment implements AutoPatternService.Payment {

        int blanks;

        Payment(int blanks) {
            this.blanks = blanks;
        }

        public boolean takeBlank() {
            if (blanks == 0) return false;
            blanks--;
            return true;
        }

        public void returnBlank() {
            blanks++;
        }
    }

    private static void failure(String expected, Runnable action) {
        try {
            action.run();
            fail();
        } catch (PatternRecipe.Failure failure) {
            assertEquals(expected, failure.code);
        }
    }

    private static PatternRecipe machine(GTRecipe recipe, ItemStack goal) throws Exception {
        java.lang.reflect.Constructor<PatternRecipe> constructor = PatternRecipe.class.getDeclaredConstructor(
            PatternRecipe.Kind.class,
            Object.class,
            gregtech.api.recipe.RecipeMap.class,
            ItemStack.class,
            Object[].class,
            int.class);
        constructor.setAccessible(true);
        return constructor.newInstance(PatternRecipe.Kind.MACHINE, recipe, null, goal, recipe.mInputs, 0);
    }

    private static GTRecipe nativeRecipe(ItemStack[] input, ItemStack[] output, int[] chances) throws Exception {
        java.lang.reflect.Field field = Class.forName("sun.misc.Unsafe")
            .getDeclaredField("theUnsafe");
        field.setAccessible(true);
        GTRecipe recipe = (GTRecipe) field.getType()
            .getMethod("allocateInstance", Class.class)
            .invoke(field.get(null), GTRecipe.class);
        recipe.mInputs = input;
        recipe.mOutputs = output;
        recipe.mOutputChances = chances;
        recipe.mFluidInputs = new net.minecraftforge.fluids.FluidStack[0];
        recipe.mFluidOutputs = new net.minecraftforge.fluids.FluidStack[0];
        recipe.mInputChances = new int[input.length];
        Arrays.fill(recipe.mInputChances, 10000);
        return recipe;
    }
}
