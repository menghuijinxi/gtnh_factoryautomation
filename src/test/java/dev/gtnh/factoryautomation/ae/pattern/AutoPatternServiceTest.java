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

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.util.IInterfaceViewable;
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
    public void fluidOnlyGoalsAreRejectedBeforeMachineMatchingOrPayment() throws Exception {
        GTRecipe raw = nativeRecipe(new ItemStack[0], new ItemStack[0], new int[0]);
        raw.mFluidOutputs = new net.minecraftforge.fluids.FluidStack[] {
            new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER, 144) };
        try {
            PatternRecipe.of(raw, "", null);
            fail("Fluid recipe browsing must not allow an item-only auto-pattern request");
        } catch (PatternRecipe.Failure failure) {
            assertEquals("unsupported_auto_recipe", failure.code);
        }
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
