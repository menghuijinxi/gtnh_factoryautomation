package dev.gtnh.factoryautomation.ae.pattern;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.storage.data.IAEStackType;
import appeng.api.util.DimensionalCoord;
import appeng.api.util.IInterfaceViewable;
import appeng.helpers.IInterfaceHost;
import appeng.util.item.AEItemStack;
import appeng.util.item.AEItemStackType;
import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import goodgenerator.api.recipe.GoodGeneratorRecipeMaps;
import goodgenerator.blocks.tileEntity.MTEPreciseAssembler;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.CommonMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTETieredMachineBlock;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gregtech.common.tileentities.machines.IDualInputInventory;
import gregtech.common.tileentities.machines.multi.compressor.MTEHIPCompressor;
import gregtech.common.tileentities.machines.multi.compressor.MTEIndustrialCompressor;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSolidifier;

/** Native GT basic and specialized multiblock machines, a loaded world and AE interface faces; no GL/game bootstrap. */
public class PatternTargetsTest {

    private static String previousThreadName;
    private static net.minecraft.block.Block previousCasing;

    @BeforeClass
    public static void fixtures() throws Exception {
        AeWebPlanTest.initializeVanilla();
        previousThreadName = Thread.currentThread()
            .getName();
        Thread.currentThread()
            .setName("Server thread");
        previousCasing = gregtech.api.GregTechAPI.sBlockCasings10;
        if (previousCasing == null)
            gregtech.api.GregTechAPI.sBlockCasings10 = allocate(gregtech.common.blocks.BlockCasings10.class);
        initializeSolidifierMolds();
    }

    @AfterClass
    public static void restoreFixtures() throws Exception {
        Thread.currentThread()
            .setName(previousThreadName);
        gregtech.api.GregTechAPI.sBlockCasings10 = previousCasing;
        AeWebPlanTest.restoreVanilla();
    }

    @Test
    public void matchesRecipeMapVoltageAndConfiguredCircuitThenChoosesSmallestCapableTier() throws Exception {
        TestWorld world = world();
        RecipeMap<?> map = allocate(RecipeMap.class), wrong = allocate(RecipeMap.class);
        ItemStack catalyst = ToolBagTestItems.ordinary(0), other = ToolBagTestItems.ordinary(0);
        PatternRecipe recipe = recipe(map, catalyst);
        List<IInterfaceViewable> providers = Arrays.asList(
            machine(world, map, 1, catalyst, 10, 0), // LV cannot run 120 EU/t
            machine(world, wrong, 2, catalyst, 20, 0),
            machine(world, map, 2, other, 30, 0),
            machine(world, map, 3, catalyst, 40, 0),
            machine(world, map, 2, catalyst, 50, 0));
        List<PatternTargets.Target> found = PatternTargets.find(recipe, providers);
        assertEquals(2, found.size());
        assertEquals(50, found.get(0).provider.getLocation().x);
        assertEquals(128, found.get(0).voltage);
        assertEquals(40, found.get(1).provider.getLocation().x);
    }

    @Test
    public void equallySuitableMachinesPreferInterfacesWithFewerInstalledPatterns() throws Exception {
        TestWorld world = world();
        RecipeMap<?> map = allocate(RecipeMap.class);
        ItemStack catalyst = ToolBagTestItems.ordinary(0);
        List<PatternTargets.Target> targets = PatternTargets.find(
            recipe(map, catalyst),
            Arrays.asList(machine(world, map, 2, catalyst, 10, 2), machine(world, map, 2, catalyst, 20, 0)));
        assertEquals(20, targets.get(0).provider.getLocation().x);
    }

    @Test
    public void interfaceFacingAnotherAcceptingInventoryIsRejectedInsteadOfSendingToWrongMachine() throws Exception {
        TestWorld world = world();
        RecipeMap<?> map = allocate(RecipeMap.class);
        ItemStack catalyst = ToolBagTestItems.ordinary(0);
        IInterfaceViewable good = machine(world, map, 2, catalyst, 10, 0);
        world.tiles.put("9,0,0", new InventoryTile());
        IInterfaceViewable ambiguous = provider(
            good.getTileEntity(),
            EnumSet.of(ForgeDirection.EAST, ForgeDirection.WEST),
            0);
        assertTrue(
            PatternTargets.find(recipe(map, catalyst), Collections.singletonList(ambiguous))
                .isEmpty());
    }

    @Test
    public void fluidExtractionGoalMatchesMachineAndInstallsANativeFluidPattern() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0), material = ToolBagTestItems.ordinary(1);
        GTRecipe raw = (GTRecipe) recipe(allocate(RecipeMap.class), circuit).nativeRecipe;
        raw.mInputs = new ItemStack[] { material, circuit };
        raw.mInputChances = new int[] { 10000, 10000 };
        raw.mEnabled = true;
        raw.mFluidOutputs = new net.minecraftforge.fluids.FluidStack[] {
            new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER, 144) };
        PatternRecipe recipe = AutoPatternServiceTest.registered(raw, null, raw.mFluidOutputs[0]);
        recipe.prepare(Collections.emptyList());
        IInterfaceViewable provider = machine(world, recipe.map, 2, circuit, 10, 0);
        MTEBasicMachineWithRecipe machine = (MTEBasicMachineWithRecipe) ((BaseMetaTileEntity) world.tiles.get("11,0,0"))
            .getMetaTileEntity();
        set(MTEBasicMachineWithRecipe.class, machine, "mTankCapacity", 1000);
        IInterfaceViewable wrongMap = machine(world, allocate(RecipeMap.class), 2, circuit, 20, 0);
        PatternTargets.Search search = PatternTargets.search(recipe, Arrays.asList(wrongMap, provider));
        List<PatternTargets.Target> targets = search.targets;
        assertEquals(search.failureCode(), 1, targets.size());
        assertSame(provider, targets.get(0).provider);
        ItemStack encoded = AutoPatternServiceTest.encodeNative(recipe);
        int[] blanks = { 1 };
        AutoPatternService.Payment payment = new AutoPatternService.Payment() {

            @Override
            public boolean takeBlank() {
                if (blanks[0] == 0) return false;
                blanks[0]--;
                return true;
            }

            @Override
            public void returnBlank() {
                blanks[0]++;
            }
        };
        AutoPatternService.Result result = AutoPatternService.installPrepared(targets, encoded, payment);
        assertFalse(result.existing);
        assertEquals(0, blanks[0]);
        assertTrue(
            AutoPatternService.samePattern(
                encoded,
                provider.getPatterns()
                    .getStackInSlot(result.slot)));
        assertTrue(AutoPatternService.installPrepared(targets, encoded, payment).existing);
        assertEquals(0, blanks[0]);
    }

    @Test
    public void fluidInterfaceFacingAnotherTankCannotSendIngredientsToTheWrongReceiver() throws Exception {
        TestWorld world = world();
        RecipeMap<?> map = allocate(RecipeMap.class);
        ItemStack catalyst = ToolBagTestItems.ordinary(0);
        PatternRecipe recipe = recipe(map, catalyst);
        net.minecraftforge.fluids.FluidStack water = new net.minecraftforge.fluids.FluidStack(
            net.minecraftforge.fluids.FluidRegistry.WATER,
            144);
        ((GTRecipe) recipe.nativeRecipe).mFluidInputs = new net.minecraftforge.fluids.FluidStack[] { water };
        recipe.inputs = new appeng.api.storage.data.IAEStack<?>[] { recipe.inputs[0],
            appeng.util.item.AEFluidStack.create(water) };
        IInterfaceViewable good = machine(world, map, 2, catalyst, 10, 0);
        MTEBasicMachineWithRecipe machine = (MTEBasicMachineWithRecipe) ((BaseMetaTileEntity) world.tiles.get("11,0,0"))
            .getMetaTileEntity();
        set(MTEBasicMachineWithRecipe.class, machine, "mTankCapacity", 1000);
        assertEquals(
            1,
            PatternTargets.find(recipe, Collections.singletonList(good))
                .size());
        world.tiles.put("9,0,0", new FluidTile());
        IInterfaceViewable ambiguous = provider(
            good.getTileEntity(),
            EnumSet.of(ForgeDirection.EAST, ForgeDirection.WEST),
            0);
        assertTrue(
            PatternTargets.find(recipe, Collections.singletonList(ambiguous))
                .isEmpty());
    }

    @Test
    public void disconnectedOrUnloadedFacesNeverCauseChunkLoading() throws Exception {
        TestWorld world = world();
        RecipeMap<?> map = allocate(RecipeMap.class);
        ItemStack catalyst = ToolBagTestItems.ordinary(0);
        IInterfaceViewable provider = machine(world, map, 2, catalyst, 10, 0);
        world.loaded = false;
        assertTrue(
            PatternTargets.find(recipe(map, catalyst), Collections.singletonList(provider))
                .isEmpty());
        assertEquals(0, world.reads);
    }

    @Test
    public void basicMachineWithTooFewIngredientSlotsIsNotChosenEvenWithEnoughVoltage() throws Exception {
        TestWorld world = world();
        RecipeMap<?> map = allocate(RecipeMap.class);
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        PatternRecipe recipe = recipe(map, circuit);
        ((GTRecipe) recipe.nativeRecipe).mInputs = new ItemStack[] { circuit, ToolBagTestItems.ordinary(1),
            ToolBagTestItems.ordinary(1) };
        ((GTRecipe) recipe.nativeRecipe).mInputChances = new int[] { 10000, 10000, 10000 };
        assertTrue(
            PatternTargets.find(recipe, Collections.singletonList(machine(world, map, 3, circuit, 10, 0)))
                .isEmpty());
    }

    @Test
    public void preciseAssemblerReceivesOnlyItsCurrentModeAndDoesNotChangeTheModeOrInventories() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler precise = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, precise, circuit, 10);
        PatternRecipe ordinary = recipe(RecipeMaps.assemblerRecipes, circuit);
        PatternRecipe special = recipe(GoodGeneratorRecipeMaps.preciseAssemblerRecipes, circuit);
        assertEquals(
            1,
            PatternTargets.find(ordinary, Collections.singletonList(provider))
                .size());
        assertEquals(
            "pattern_target_mode_mismatch",
            PatternTargets.search(special, Collections.singletonList(provider))
                .failureCode());
        set(MTEMultiBlockBase.class, precise, "machineMode", 0);
        assertEquals(
            1,
            PatternTargets.find(special, Collections.singletonList(provider))
                .size());
        assertEquals(
            "pattern_target_mode_mismatch",
            PatternTargets.search(ordinary, Collections.singletonList(provider))
                .failureCode());
        assertEquals(0, precise.getMachineMode());
        assertSame(
            circuit,
            precise.mInputBusses.get(0)
                .getStackInSlot(0));
        assertEquals(0, circuit.stackSize);
        assertEquals(0, precise.mProgresstime);
        assertEquals(0, precise.mMaxProgresstime);
    }

    @Test
    public void preciseAssemblerChecksCasingTierAndMachineVoltageRatherThanEnergyHatchAlone() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler precise = precise(0, 0, 1);
        IInterfaceViewable provider = multiblock(world, precise, circuit, 10);
        PatternRecipe special = recipe(GoodGeneratorRecipeMaps.preciseAssemblerRecipes, circuit);
        ((GTRecipe) special.nativeRecipe).mSpecialValue = 2;
        assertEquals(
            "pattern_target_tier_insufficient",
            PatternTargets.search(special, Collections.singletonList(provider))
                .failureCode());
        precise.setCasingTier(1);
        assertEquals(
            "pattern_target_power_insufficient",
            PatternTargets.search(special, Collections.singletonList(provider))
                .failureCode());
        precise.setMachineTier(2);
        assertEquals(
            1,
            PatternTargets.find(special, Collections.singletonList(provider))
                .size());
    }

    @Test
    public void hipRecipesSkipBasicAndIndustrialCompressorsAndSelectOnlyTheHipInputBus() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        PatternRecipe recipe = compressed(circuit, 1);
        IInterfaceViewable basic = machine(world, RecipeMaps.compressorRecipes, 2, circuit, 10, 0);
        IInterfaceViewable industrial = multiblock(world, allocate(ReadOnlyIndustrialCompressor.class), circuit, 20);
        IInterfaceViewable hip = multiblock(world, allocate(ReadOnlyHipCompressor.class), circuit, 30);
        List<PatternTargets.Target> targets = PatternTargets.find(recipe, Arrays.asList(basic, industrial, hip));
        assertEquals(1, targets.size());
        assertSame(hip, targets.get(0).provider);
        assertEquals(
            "pattern_target_hip_required",
            PatternTargets.search(recipe, Arrays.asList(basic, industrial))
                .failureCode());
        List<PatternTargets.Target> ordinaryTargets = PatternTargets
            .find(compressed(circuit, 0), Arrays.asList(basic, industrial, hip));
        assertEquals(2, ordinaryTargets.size());
        assertSame(basic, ordinaryTargets.get(0).provider);
        assertSame(industrial, ordinaryTargets.get(1).provider);
        assertSame(
            circuit,
            ((ReadOnlyHipCompressor) ((BaseMetaTileEntity) targets.get(0).machine).getMetaTileEntity()).mInputBusses
                .get(0)
                .getStackInSlot(0));
    }

    @Test
    public void ordinaryCompressorRecipesWithMissingOrZeroTierRejectHipOnlyDestinations() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyHipCompressor hip = allocate(ReadOnlyHipCompressor.class);
        IInterfaceViewable provider = multiblock(world, hip, circuit, 10);
        for (PatternRecipe recipe : Arrays
            .asList(recipe(RecipeMaps.compressorRecipes, circuit), compressed(circuit, 0))) {
            PatternTargets.Search search = PatternTargets.search(recipe, Collections.singletonList(provider));
            assertTrue(search.targets.isEmpty());
            assertEquals("pattern_target_compressor_required", search.failureCode());
        }
        assertSame(
            circuit,
            hip.mInputBusses.get(0)
                .getStackInSlot(0));
        assertNull(
            provider.getPatterns()
                .getStackInSlot(0));
        assertEquals(0, hip.getUpdateData());
        assertEquals(0, hip.mMaxProgresstime);
    }

    @Test
    public void hipNeverReceivesBlackHoleRecipesAndRejectsOverheatedHipRecipesWithoutStartingThem() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyHipCompressor hip = allocate(ReadOnlyHipCompressor.class);
        IInterfaceViewable provider = multiblock(world, hip, circuit, 10);
        assertEquals(
            "pattern_target_black_hole_required",
            PatternTargets.search(compressed(circuit, 2), Collections.singletonList(provider))
                .failureCode());
        set(MTEHIPCompressor.class, hip, "overheated", true);
        assertEquals(
            "pattern_target_overheated",
            PatternTargets.search(compressed(circuit, 1), Collections.singletonList(provider))
                .failureCode());
        PatternTargets.Search ordinary = PatternTargets
            .search(compressed(circuit, 0), Collections.singletonList(provider));
        assertTrue(ordinary.targets.isEmpty());
        assertEquals("pattern_target_compressor_required", ordinary.failureCode());
        assertEquals(1, hip.getUpdateData());
        assertEquals(0, hip.mMaxProgresstime);
    }

    @Test
    public void sharedInputBusUsesAnyControllerWhoseModeMatches() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler first = precise(0, 2, 2), second = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, first, circuit, 10);
        multiblock(world, second, circuit, 20);
        second.mInputBusses.clear();
        second.mInputBusses.add(first.mInputBusses.get(0));
        List<PatternTargets.Target> targets = PatternTargets
            .find(recipe(RecipeMaps.assemblerRecipes, circuit), Collections.singletonList(provider));
        assertEquals(1, targets.size());
        assertSame(second.getBaseMetaTileEntity(), targets.get(0).machine);
        second.mMachine = false;
        assertTrue(
            PatternTargets.find(recipe(RecipeMaps.assemblerRecipes, circuit), Collections.singletonList(provider))
                .isEmpty());
        second.mMachine = true;
        first.mInputBusses.get(0).mInventory[0] = null;
        assertEquals(
            "pattern_target_catalyst_missing",
            PatternTargets.search(recipe(RecipeMaps.assemblerRecipes, circuit), Collections.singletonList(provider))
                .failureCode());
    }

    @Test
    public void sharedInputBusCanChangeItsCapableOwnerBeforeAndDuringPayment() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler first = precise(1, 2, 2), second = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, first, circuit, 10);
        multiblock(world, second, circuit, 20);
        second.mInputBusses.clear();
        second.mInputBusses.add(first.mInputBusses.get(0));
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, circuit);
        List<PatternTargets.Target> targets = PatternTargets.find(recipe, Collections.singletonList(provider));
        first.mMachine = false;
        targets.get(0)
            .validate();
        int[] paid = { 0 };
        ItemStack encoded = ToolBagTestItems.ordinary(1);
        encoded.setTagCompound(new net.minecraft.nbt.NBTTagCompound());
        AutoPatternService.installPrepared(targets, encoded, new AutoPatternService.Payment() {

            public boolean takeBlank() {
                paid[0]++;
                first.mMachine = true;
                second.mMachine = false;
                return true;
            }

            public void returnBlank() {
                throw new AssertionError("Another owner still supports the recipe");
            }
        });
        assertEquals(1, paid[0]);
        assertNotNull(
            provider.getPatterns()
                .getStackInSlot(0));
        first.mMachine = false;
        try {
            targets.get(0)
                .validate();
            fail("No owner remains formed");
        } catch (PatternRecipe.Failure failure) {
            assertEquals("pattern_target_unformed", failure.code);
        }
    }

    @Test
    public void sharedInputBusAcceptsDifferentMachineTypes() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyHipCompressor first = allocate(ReadOnlyHipCompressor.class);
        ReadOnlyIndustrialCompressor second = allocate(ReadOnlyIndustrialCompressor.class);
        IInterfaceViewable provider = multiblock(world, first, circuit, 10);
        multiblock(world, second, circuit, 20);
        second.mInputBusses.clear();
        second.mInputBusses.add(first.mInputBusses.get(0));
        List<PatternTargets.Target> ordinary = PatternTargets
            .find(compressed(circuit, 0), Collections.singletonList(provider));
        assertEquals(1, ordinary.size());
        assertSame(second.getBaseMetaTileEntity(), ordinary.get(0).machine);
        // A HIP-only recipe can still use the shared bus even though the ordinary compressor cannot run it.
        List<PatternTargets.Target> hip = PatternTargets
            .find(compressed(circuit, 1), Collections.singletonList(provider));
        assertEquals(1, hip.size());
        assertSame(first.getBaseMetaTileEntity(), hip.get(0).machine);
        ordinary.get(0)
            .validate();
        hip.get(0)
            .validate();
        second.mMachine = false;
        try {
            ordinary.get(0)
                .validate();
            fail("An ordinary recipe must not fall back to HIP when the shared industrial compressor stops working");
        } catch (PatternRecipe.Failure failure) {
            assertEquals("pattern_target_compressor_required", failure.code);
        }
        hip.get(0)
            .validate();
    }

    @Test
    public void multipleInputFacesCanUseACommonCapableOwnerOfTheSharedBus() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler first = precise(1, 2, 2), second = precise(1, 2, 2);
        IInterfaceViewable initial = multiblock(world, first, circuit, 10);
        multiblock(world, second, circuit, 20);
        second.mInputBusses.add(first.mInputBusses.get(0));
        BaseMetaTileEntity south = (BaseMetaTileEntity) second.mInputBusses.get(0)
            .getBaseMetaTileEntity();
        south.xCoord = 10;
        south.zCoord = 1;
        set(BaseMetaTileEntity.class, south, "mFacing", ForgeDirection.NORTH);
        world.tiles.put("10,0,1", south);
        IInterfaceViewable provider = provider(
            initial.getTileEntity(),
            EnumSet.of(ForgeDirection.EAST, ForgeDirection.SOUTH),
            0);
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, circuit);
        List<PatternTargets.Target> targets = PatternTargets.find(recipe, Collections.singletonList(provider));
        assertEquals(1, targets.size());
        assertSame(second.getBaseMetaTileEntity(), targets.get(0).machine);
        second.mInputBusses.remove(first.mInputBusses.get(0));
        assertEquals(
            "pattern_target_ambiguous",
            PatternTargets.search(recipe, Collections.singletonList(provider))
                .failureCode());
    }

    @Test
    public void sharedInputBusRefundsIfEveryOwnerStopsSupportingTheRecipeDuringPayment() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler first = precise(1, 2, 2), second = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, first, circuit, 10);
        multiblock(world, second, circuit, 20);
        second.mInputBusses.add(first.mInputBusses.get(0));
        List<PatternTargets.Target> targets = PatternTargets
            .find(recipe(RecipeMaps.assemblerRecipes, circuit), Collections.singletonList(provider));
        int[] refunded = { 0 };
        try {
            AutoPatternService.installPrepared(targets, ToolBagTestItems.ordinary(1), new AutoPatternService.Payment() {

                public boolean takeBlank() {
                    first.mMachine = second.mMachine = false;
                    return true;
                }

                public void returnBlank() {
                    refunded[0]++;
                }
            });
            fail("No shared owner remains capable");
        } catch (PatternRecipe.Failure failure) {
            assertEquals("pattern_target_unformed", failure.code);
        }
        assertEquals(1, refunded[0]);
        assertNull(
            provider.getPatterns()
                .getStackInSlot(0));
    }

    @Test
    public void sharedInputBusIgnoresOwnersWithInsufficientPowerOrCasing() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler first = precise(0, 1, 2), second = precise(0, 2, 2);
        IInterfaceViewable provider = multiblock(world, first, circuit, 10);
        multiblock(world, second, circuit, 20);
        second.mInputBusses.clear();
        second.mInputBusses.add(first.mInputBusses.get(0));
        PatternRecipe recipe = recipe(GoodGeneratorRecipeMaps.preciseAssemblerRecipes, circuit);
        ((GTRecipe) recipe.nativeRecipe).mSpecialValue = 3;
        List<PatternTargets.Target> targets = PatternTargets.find(recipe, Collections.singletonList(provider));
        assertEquals(1, targets.size());
        assertSame(second.getBaseMetaTileEntity(), targets.get(0).machine);
        first.setCasingTier(2);
        first.setMachineTier(0);
        assertEquals(
            1,
            PatternTargets.find(recipe, Collections.singletonList(provider))
                .size());
        second.setMachineTier(0);
        assertEquals(
            "pattern_target_power_insufficient",
            PatternTargets.search(recipe, Collections.singletonList(provider))
                .failureCode());
    }

    @Test
    public void sharingOneBusDoesNotAssignTheControllersOtherBussesToTheSharedGroup() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler first = precise(1, 2, 2), second = precise(0, 2, 2);
        IInterfaceViewable provider = multiblock(world, first, circuit, 10);
        multiblock(world, second, circuit, 20);
        second.mInputBusses.add(first.mInputBusses.get(0));
        MTEHatchInputBus ownBus = allocate(MTEHatchInputBus.class);
        set(CommonMetaTileEntity.class, ownBus, "mInventory", new ItemStack[] { circuit });
        first.mInputBusses.add(ownBus);
        BaseMetaTileEntity input = base(world, ownBus, 31);
        set(BaseMetaTileEntity.class, input, "mFacing", ForgeDirection.WEST);
        world.tiles.put("31,0,0", input);
        TileEntity own = new TileEntity();
        own.setWorldObj(world);
        own.xCoord = 30;
        IInterfaceViewable unshared = provider(own, EnumSet.of(ForgeDirection.EAST), 0);
        PatternRecipe recipe = recipe(GoodGeneratorRecipeMaps.preciseAssemblerRecipes, circuit);
        assertEquals(
            1,
            PatternTargets.find(recipe, Collections.singletonList(provider))
                .size());
        assertEquals(
            "pattern_target_mode_mismatch",
            PatternTargets.search(recipe, Collections.singletonList(unshared))
                .failureCode());
    }

    @Test
    public void reportsTheConfiguredBusFailureAndRechecksModeBeforePatternPayment() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler precise = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, precise, circuit, 10);
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, circuit);
        List<PatternTargets.Target> targets = PatternTargets.find(recipe, Collections.singletonList(provider));
        precise.mInputBusses.get(0).mInventory[0] = ToolBagTestItems.ordinary(0);
        assertEquals(
            "pattern_target_catalyst_missing",
            PatternTargets.search(recipe, Collections.singletonList(provider))
                .failureCode());
        precise.mInputBusses.get(0).mInventory[0] = circuit;
        set(MTEMultiBlockBase.class, precise, "machineMode", 0);
        try {
            AutoPatternService.installPrepared(targets, ToolBagTestItems.ordinary(1), new AutoPatternService.Payment() {

                public boolean takeBlank() {
                    throw new AssertionError("Mode must be rechecked before payment");
                }

                public void returnBlank() {
                    throw new AssertionError("Nothing was paid");
                }
            });
            fail("Changed mode must reject installation");
        } catch (PatternRecipe.Failure failure) {
            assertEquals("pattern_target_mode_mismatch", failure.code);
        }
        assertNull(
            provider.getPatterns()
                .getStackInSlot(0));
    }

    @Test
    public void refundsTheBlankIfMachineModeChangesDuringPaymentWithoutWritingAPattern() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler precise = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, precise, circuit, 10);
        List<PatternTargets.Target> targets = PatternTargets
            .find(recipe(RecipeMaps.assemblerRecipes, circuit), Collections.singletonList(provider));
        int[] paid = { 0 }, refunded = { 0 };
        try {
            AutoPatternService.installPrepared(targets, ToolBagTestItems.ordinary(1), new AutoPatternService.Payment() {

                public boolean takeBlank() {
                    paid[0]++;
                    try {
                        set(MTEMultiBlockBase.class, precise, "machineMode", 0);
                    } catch (Exception failed) {
                        throw new AssertionError(failed);
                    }
                    return true;
                }

                public void returnBlank() {
                    refunded[0]++;
                }
            });
            fail("Changed mode must reject installation even after payment");
        } catch (PatternRecipe.Failure failure) {
            assertEquals("pattern_target_mode_mismatch", failure.code);
        }
        assertEquals(1, paid[0]);
        assertEquals(1, refunded[0]);
        assertNull(
            provider.getPatterns()
                .getStackInSlot(0));
        assertSame(
            circuit,
            precise.mInputBusses.get(0)
                .getStackInSlot(0));
        assertEquals(0, precise.mMaxProgresstime);
    }

    @Test
    public void anUnformedMachineReportsItsStructureInsteadOfAcceptingAStaleInputBus() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler precise = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, precise, circuit, 10);
        precise.mMachine = false;
        PatternTargets.Search result = PatternTargets
            .search(recipe(RecipeMaps.assemblerRecipes, circuit), Collections.singletonList(provider));
        assertTrue(result.targets.isEmpty());
        assertEquals("pattern_target_unformed", result.failureCode());
        assertFalse(precise.mMachine);
    }

    @Test
    public void ordinaryInputBusReadsTheGhostCircuitWithEmptyMaterialSlots() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler machine = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, machine, null, 10);
        MTEHatchInputBus bus = machine.mInputBusses.get(0);
        set(CommonMetaTileEntity.class, bus, "mInventory", new ItemStack[bus.getCircuitSlot() + 1]);
        bus.mInventory[bus.getCircuitSlot()] = circuit;
        assertEquals(
            1,
            PatternTargets.find(recipe(RecipeMaps.assemblerRecipes, circuit), Collections.singletonList(provider))
                .size());
        assertSame(circuit, bus.getStackInSlot(bus.getCircuitSlot()));
        assertEquals(0, circuit.stackSize);
    }

    @Test
    public void unrelatedDualInputBusKeepsItsNativeSharedConfigurationContract() throws Exception {
        TestWorld world = world();
        ItemStack mold = ToolBagTestItems.ordinary(0), circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler machine = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, machine, null, 10);
        LocalDualInputBus bus = localDualBus(world, machine, mold, circuit, 11);
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, mold);
        ((GTRecipe) recipe.nativeRecipe).mInputs = new ItemStack[] { mold, circuit };
        ((GTRecipe) recipe.nativeRecipe).mInputChances = new int[] { 10000, 10000 };
        recipe.catalysts.add(circuit);
        assertEquals(
            "pattern_target_catalyst_missing",
            PatternTargets.search(recipe, Collections.singletonList(provider))
                .failureCode());
        assertSame(mold, bus.mInventory[0]);
        assertSame(circuit, bus.mInventory[1]);
        assertEquals(0, mold.stackSize);
        assertEquals(0, circuit.stackSize);
        assertEquals(0, machine.mMaxProgresstime);
        bus.sharedItems = new ItemStack[] { mold, circuit };
        assertEquals(
            1,
            PatternTargets.find(recipe, Collections.singletonList(provider))
                .size());
    }

    @Test
    public void solidifierHatchChecksItsGhostMoldAndCircuitWithoutRequiringAnItemInputBus() throws Exception {
        TestWorld world = world();
        ItemStack mold = ToolBagTestItems.ordinary(0), circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler machine = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, machine, null, 10);
        MTEHatchSolidifier hatch = allocate(MTEHatchSolidifier.class);
        set(CommonMetaTileEntity.class, hatch, "mInventory", new ItemStack[4]);
        hatch.mInventory[MTEHatchSolidifier.moldSlot] = mold;
        hatch.mInventory[hatch.getCircuitSlot()] = circuit;
        machine.mInputBusses.clear();
        machine.mInputHatches.add(hatch);
        BaseMetaTileEntity input = base(world, hatch, 11);
        set(BaseMetaTileEntity.class, input, "mFacing", ForgeDirection.WEST);
        world.tiles.put("11,0,0", input);
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, mold);
        ((GTRecipe) recipe.nativeRecipe).mInputs = new ItemStack[] { mold, circuit };
        ((GTRecipe) recipe.nativeRecipe).mInputChances = new int[] { 10000, 10000 };
        recipe.catalysts.add(circuit);
        fluidOnly(recipe);
        assertEquals(
            1,
            PatternTargets.find(recipe, Collections.singletonList(provider))
                .size());
        hatch.mInventory[MTEHatchSolidifier.moldSlot] = ToolBagTestItems.ordinary(0);
        assertEquals(
            "pattern_target_catalyst_missing",
            PatternTargets.search(recipe, Collections.singletonList(provider))
                .failureCode());
        hatch.mInventory[MTEHatchSolidifier.moldSlot] = mold;
        hatch.mInventory[hatch.getCircuitSlot()] = null;
        assertEquals(
            "pattern_target_catalyst_missing",
            PatternTargets.search(recipe, Collections.singletonList(provider))
                .failureCode());
        assertSame(mold, hatch.mInventory[MTEHatchSolidifier.moldSlot]);
        hatch.mInventory[hatch.getCircuitSlot()] = circuit;
        recipe.inputs = new appeng.api.storage.data.IAEStack<?>[] { recipe.inputs[0],
            AEItemStack.create(ToolBagTestItems.ordinary(1)) };
        assertTrue(
            "A solidifier hatch cannot receive consumed item ingredients",
            PatternTargets.find(recipe, Collections.singletonList(provider))
                .isEmpty());
    }

    @Test
    public void fluidHatchCannotSupplyCatalystsFromAnUnconnectedBus() throws Exception {
        TestWorld world = world();
        ItemStack mold = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler machine = precise(1, 2, 2);
        IInterfaceViewable provider = multiblock(world, machine, mold, 10);
        gregtech.api.metatileentity.implementations.MTEHatchInput hatch = allocate(
            gregtech.api.metatileentity.implementations.MTEHatchInput.class);
        set(CommonMetaTileEntity.class, hatch, "mInventory", new ItemStack[0]);
        machine.mInputHatches.add(hatch);
        BaseMetaTileEntity input = base(world, hatch, 11);
        set(BaseMetaTileEntity.class, input, "mFacing", ForgeDirection.WEST);
        world.tiles.put("11,0,0", input);
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, mold);
        fluidOnly(recipe);
        assertTrue(
            PatternTargets.find(recipe, Collections.singletonList(provider))
                .isEmpty());
    }

    private static void fluidOnly(PatternRecipe recipe) {
        net.minecraftforge.fluids.FluidStack water = new net.minecraftforge.fluids.FluidStack(
            net.minecraftforge.fluids.FluidRegistry.WATER,
            144);
        ((GTRecipe) recipe.nativeRecipe).mFluidInputs = new net.minecraftforge.fluids.FluidStack[] { water };
        recipe.inputs = new appeng.api.storage.data.IAEStack<?>[] { appeng.util.item.AEFluidStack.create(water) };
    }

    @Test
    public void ordinaryInputBusRejectsFluidIngredientsForExternalAndEmbeddedProviders() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler machine = precise(1, 2, 2);
        IInterfaceViewable external = multiblock(world, machine, circuit, 10);
        IInterfaceViewable embedded = embeddedProvider(
            (TileEntity) machine.mInputBusses.get(0)
                .getBaseMetaTileEntity());
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, circuit);
        // A fluid output does not need a fluid INPUT path.
        ((GTRecipe) recipe.nativeRecipe).mFluidOutputs = new net.minecraftforge.fluids.FluidStack[] {
            new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER, 144) };
        assertEquals(
            1,
            PatternTargets.find(recipe, Collections.singletonList(embedded))
                .size());
        appeng.api.storage.data.IAEStack<?> item = recipe.inputs[0];
        fluidOnly(recipe);
        for (boolean mixed : new boolean[] { false, true }) {
            if (mixed) recipe.inputs = new appeng.api.storage.data.IAEStack<?>[] { item, recipe.inputs[0] };
            for (IInterfaceViewable provider : Arrays.asList(external, embedded)) {
                PatternTargets.Search search = PatternTargets.search(recipe, Collections.singletonList(provider));
                assertTrue("An item-only input bus must reject fluid ingredients", search.targets.isEmpty());
                assertEquals(PatternTargetFailure.PATH.code, search.failureCode());
                assertNull(
                    provider.getPatterns()
                        .getStackInSlot(0));
            }
        }
    }

    @Test
    public void fluidHatchRejectsConsumedItemsEvenWithAnUnconnectedItemBusOnItsController() throws Exception {
        TestWorld world = world();
        ReadOnlyPreciseAssembler machine = precise(1, 2, 2);
        IInterfaceViewable external = multiblock(world, machine, null, 10);
        gregtech.api.metatileentity.implementations.MTEHatchInput hatch = allocate(
            gregtech.api.metatileentity.implementations.MTEHatchInput.class);
        set(CommonMetaTileEntity.class, hatch, "mInventory", new ItemStack[0]);
        machine.mInputHatches.add(hatch);
        BaseMetaTileEntity input = base(world, hatch, 11);
        set(BaseMetaTileEntity.class, input, "mFacing", ForgeDirection.WEST);
        world.tiles.put("11,0,0", input);
        IInterfaceViewable embedded = embeddedProvider(input);
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, ToolBagTestItems.ordinary(0));
        recipe.catalysts.clear();
        fluidOnly(recipe);
        for (IInterfaceViewable provider : Arrays.asList(external, embedded)) assertEquals(
            1,
            PatternTargets.find(recipe, Collections.singletonList(provider))
                .size());
        recipe.inputs = new appeng.api.storage.data.IAEStack<?>[] { recipe.inputs[0],
            AEItemStack.create(ToolBagTestItems.ordinary(1)) };
        for (IInterfaceViewable provider : Arrays.asList(external, embedded)) {
            PatternTargets.Search search = PatternTargets.search(recipe, Collections.singletonList(provider));
            assertTrue("A fluid hatch cannot borrow an unconnected bus's material path", search.targets.isEmpty());
            assertEquals(PatternTargetFailure.PATH.code, search.failureCode());
        }
    }

    @Test
    public void embeddedSolidifierKeepsGhostMoldsButRejectsConsumedItemIngredients() throws Exception {
        TestWorld world = world();
        ItemStack mold = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler machine = precise(1, 2, 2);
        multiblock(world, machine, null, 10);
        MTEHatchSolidifier hatch = allocate(MTEHatchSolidifier.class);
        set(CommonMetaTileEntity.class, hatch, "mInventory", new ItemStack[4]);
        hatch.mInventory[MTEHatchSolidifier.moldSlot] = mold;
        machine.mInputBusses.clear();
        machine.mInputHatches.add(hatch);
        BaseMetaTileEntity input = base(world, hatch, 11);
        IInterfaceViewable embedded = embeddedProvider(input);
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, mold);
        fluidOnly(recipe);
        assertEquals(
            1,
            PatternTargets.find(recipe, Collections.singletonList(embedded))
                .size());
        recipe.inputs = new appeng.api.storage.data.IAEStack<?>[] { recipe.inputs[0],
            AEItemStack.create(ToolBagTestItems.ordinary(1)) };
        PatternTargets.Search search = PatternTargets.search(recipe, Collections.singletonList(embedded));
        assertTrue("Mold configuration is not an item ingredient input", search.targets.isEmpty());
        assertEquals(PatternTargetFailure.PATH.code, search.failureCode());
        assertSame(mold, hatch.mInventory[MTEHatchSolidifier.moldSlot]);
        assertEquals(0, mold.stackSize);
    }

    @Test
    public void mixedIngredientsCanUseBothActualInputFacesOfTheSameController() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler machine = precise(1, 2, 2);
        IInterfaceViewable external = multiblock(world, machine, circuit, 10);
        gregtech.api.metatileentity.implementations.MTEHatchInput hatch = allocate(
            gregtech.api.metatileentity.implementations.MTEHatchInput.class);
        set(CommonMetaTileEntity.class, hatch, "mInventory", new ItemStack[0]);
        machine.mInputHatches.add(hatch);
        BaseMetaTileEntity input = base(world, hatch, 9);
        set(BaseMetaTileEntity.class, input, "mFacing", ForgeDirection.EAST);
        world.tiles.put("9,0,0", input);
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, circuit);
        appeng.api.storage.data.IAEStack<?> item = recipe.inputs[0];
        fluidOnly(recipe);
        recipe.inputs = new appeng.api.storage.data.IAEStack<?>[] { item, recipe.inputs[0] };
        assertTrue(
            PatternTargets.find(recipe, Collections.singletonList(external))
                .isEmpty());
        IInterfaceViewable both = provider(
            external.getTileEntity(),
            EnumSet.of(ForgeDirection.EAST, ForgeDirection.WEST),
            0);
        assertEquals(
            1,
            PatternTargets.find(recipe, Collections.singletonList(both))
                .size());
    }

    @Test
    public void embeddedDualInputRechecksFluidCapabilityBeforeWritingAndRefundsTheBlank() throws Exception {
        TestWorld world = world();
        ItemStack circuit = ToolBagTestItems.ordinary(0);
        ReadOnlyPreciseAssembler machine = precise(1, 2, 2);
        IInterfaceViewable external = multiblock(world, machine, null, 10);
        LocalDualInputBus bus = localDualBus(world, machine, circuit, null, 11);
        bus.sharedItems = new ItemStack[] { circuit };
        IInterfaceViewable embedded = embeddedProvider((TileEntity) bus.getBaseMetaTileEntity());
        PatternRecipe recipe = recipe(RecipeMaps.assemblerRecipes, circuit);
        appeng.api.storage.data.IAEStack<?> item = recipe.inputs[0];
        fluidOnly(recipe);
        recipe.inputs = new appeng.api.storage.data.IAEStack<?>[] { item, recipe.inputs[0] };
        assertEquals(
            1,
            PatternTargets.find(recipe, Collections.singletonList(external))
                .size());
        List<PatternTargets.Target> targets = PatternTargets.find(recipe, Collections.singletonList(embedded));
        assertEquals(1, targets.size());
        ItemStack encoded = ToolBagTestItems.ordinary(1);
        encoded.setTagCompound(new net.minecraft.nbt.NBTTagCompound());
        int[] blanks = { 1 };
        PatternRecipe.Failure failure = assertThrows(
            PatternRecipe.Failure.class,
            () -> AutoPatternService.installPrepared(targets, encoded, new AutoPatternService.Payment() {

                @Override
                public boolean takeBlank() {
                    blanks[0]--;
                    bus.itemOnly = true;
                    return true;
                }

                @Override
                public void returnBlank() {
                    blanks[0]++;
                }
            }));
        assertEquals(PatternTargetFailure.PATH.code, failure.code);
        assertEquals(1, blanks[0]);
        assertNull(
            embedded.getPatterns()
                .getStackInSlot(0));
        assertEquals(0, machine.mMaxProgresstime);
    }

    private static void initializeSolidifierMolds(String... additionalTypes) throws Exception {
        List<Object[]> saved = new ArrayList<>();
        try {
            for (Class<?> type : new Class<?>[] { gregtech.api.enums.ItemList.class, ggfab.GGItemList.class }) {
                Field stack = type.getDeclaredField("mStack"), unset = type.getDeclaredField("mHasNotBeenSet");
                stack.setAccessible(true);
                unset.setAccessible(true);
                for (Object value : type.getEnumConstants()) {
                    String name = ((Enum<?>) value).name();
                    if (!name.startsWith("Shape_Mold_") && !name.endsWith("Mold")) continue;
                    saved.add(new Object[] { value, stack, stack.get(value), unset, unset.get(value) });
                    stack.set(value, ToolBagTestItems.ordinary(1));
                    unset.set(value, false);
                }
            }
            Class.forName(MTEHatchSolidifier.class.getName());
            for (String type : additionalTypes) Class.forName(type);
        } finally {
            for (Object[] value : saved) {
                ((Field) value[1]).set(value[0], value[2]);
                ((Field) value[3]).set(value[0], value[4]);
            }
        }
    }

    private static LocalDualInputBus localDualBus(TestWorld world, MTEMultiBlockBase machine, ItemStack mold,
        ItemStack circuit, int x) throws Exception {
        LocalDualInputBus bus = allocate(LocalDualInputBus.class);
        set(CommonMetaTileEntity.class, bus, "mInventory", new ItemStack[] { mold, circuit });
        BaseMetaTileEntity input = base(world, bus, x);
        set(BaseMetaTileEntity.class, input, "mFacing", ForgeDirection.WEST);
        machine.mInputBusses.clear();
        machine.mDualInputHatches.add(bus);
        world.tiles.put(x + ",0,0", input);
        return bus;
    }

    /** An unrelated dual hatch must continue to supply configuration through its declared shared items. */
    private static final class LocalDualInputBus extends MTEHatchInputBus implements IDualInputHatch {

        ItemStack[] sharedItems;
        boolean itemOnly;

        private LocalDualInputBus() {
            super("unused", 0, null, null);
        }

        @Override
        public ItemStack[] getSharedItems() {
            return sharedItems == null ? new ItemStack[0] : sharedItems;
        }

        @Override
        public int getCircuitSlot() {
            return 1;
        }

        @Override
        public boolean supportsFluids() {
            return !itemOnly;
        }

        @Override
        public java.util.Iterator<? extends IDualInputInventory> inventories() {
            throw new AssertionError("Must not inspect transient recipe buffers");
        }

        @Override
        public java.util.Optional<IDualInputInventory> getFirstNonEmptyInventory() {
            throw new AssertionError("Must not inspect transient recipe buffers");
        }
    }

    private static PatternRecipe compressed(ItemStack circuit, int tier) throws Exception {
        PatternRecipe recipe = recipe(RecipeMaps.compressorRecipes, circuit);
        ((GTRecipe) recipe.nativeRecipe).getMetadataStorage()
            .store(gregtech.api.util.GTRecipeConstants.COMPRESSION_TIER, tier);
        return recipe;
    }

    private static ReadOnlyPreciseAssembler precise(int mode, int casing, int machineTier) throws Exception {
        ReadOnlyPreciseAssembler precise = allocate(ReadOnlyPreciseAssembler.class);
        set(MTEMultiBlockBase.class, precise, "machineMode", mode);
        precise.setCasingTier(casing);
        precise.setMachineTier(machineTier);
        set(MTEPreciseAssembler.class, precise, "energyHatchTier", 5);
        return precise;
    }

    private static IInterfaceViewable multiblock(TestWorld world, MTEMultiBlockBase machine, ItemStack circuit, int x)
        throws Exception {
        BaseMetaTileEntity controller = base(world, machine, x + 2);
        machine.mMachine = true;
        set(MTEMultiBlockBase.class, machine, "mInputBusses", new ArrayList<>());
        set(MTEMultiBlockBase.class, machine, "mInputHatches", new ArrayList<>());
        set(MTEMultiBlockBase.class, machine, "mDualInputHatches", new ArrayList<>());
        MTEHatchInputBus bus = allocate(MTEHatchInputBus.class);
        set(CommonMetaTileEntity.class, bus, "mInventory", new ItemStack[] { circuit });
        BaseMetaTileEntity input = base(world, bus, x + 1);
        set(BaseMetaTileEntity.class, input, "mFacing", ForgeDirection.WEST);
        machine.mInputBusses.add(bus);
        world.loadedTileEntityList.add(controller);
        world.tiles.put((x + 1) + ",0,0", input);
        TileEntity own = new TileEntity() {

            @Override
            public void markDirty() {}
        };
        own.setWorldObj(world);
        own.xCoord = x;
        return provider(own, EnumSet.of(ForgeDirection.EAST), 0);
    }

    private static BaseMetaTileEntity base(TestWorld world, MetaTileEntity machine, int x) throws Exception {
        BaseMetaTileEntity base = allocate(BaseMetaTileEntity.class);
        base.setWorldObj(world);
        base.xCoord = x;
        gregtech.common.covers.Cover[] covers = new gregtech.common.covers.Cover[6];
        Arrays.fill(covers, allocate(gregtech.common.covers.CoverNone.class));
        set(gregtech.api.metatileentity.CoverableTileEntity.class, base, "covers", covers);
        set(BaseMetaTileEntity.class, base, "mMetaTileEntity", machine);
        set(gregtech.api.metatileentity.CommonBaseMetaTileEntity.class, base, "mMetaTileEntityValid", true);
        set(MetaTileEntity.class, machine, "mBaseMetaTileEntity", base);
        return base;
    }

    private static final class ReadOnlyPreciseAssembler extends MTEPreciseAssembler {

        private ReadOnlyPreciseAssembler() {
            super("unused");
        }

        @Override
        public long getMaxInputVoltage() {
            return 8192;
        }

        @Override
        public gregtech.api.recipe.check.CheckRecipeResult checkProcessing() {
            throw new AssertionError("Must not run machine");
        }

        @Override
        public void setMachineMode(int mode) {
            throw new AssertionError("Must not switch mode");
        }
    }

    private static final class ReadOnlyHipCompressor extends MTEHIPCompressor {

        private ReadOnlyHipCompressor() {
            super("unused");
        }

        @Override
        public long getMaxInputVoltage() {
            return 128;
        }

        @Override
        public gregtech.api.recipe.check.CheckRecipeResult checkProcessing() {
            throw new AssertionError("Must not run machine");
        }
    }

    private static final class ReadOnlyIndustrialCompressor extends MTEIndustrialCompressor {

        private ReadOnlyIndustrialCompressor() {
            super("unused");
        }

        @Override
        public long getMaxInputVoltage() {
            return 128;
        }

        @Override
        public gregtech.api.recipe.check.CheckRecipeResult checkProcessing() {
            throw new AssertionError("Must not run machine");
        }
    }

    private static IInterfaceViewable machine(TestWorld world, RecipeMap<?> map, int tier, ItemStack circuit, int x,
        int patterns) throws Exception {
        BaseMetaTileEntity base = allocate(BaseMetaTileEntity.class);
        base.setWorldObj(world);
        base.xCoord = x + 1;
        set(gregtech.api.metatileentity.CoverableTileEntity.class, base, "covers", new gregtech.common.covers.Cover[6]);
        MTEBasicMachineWithRecipe machine = allocate(MTEBasicMachineWithRecipe.class);
        set(BaseMetaTileEntity.class, base, "mMetaTileEntity", machine);
        set(gregtech.api.metatileentity.CommonBaseMetaTileEntity.class, base, "mMetaTileEntityValid", true);
        set(MetaTileEntity.class, machine, "mBaseMetaTileEntity", base);
        set(CommonMetaTileEntity.class, machine, "mInventory", new ItemStack[10]);
        set(MTEBasicMachineWithRecipe.class, machine, "mRecipes", map);
        set(MTETieredMachineBlock.class, machine, "mTier", (byte) tier);
        set(MTEBasicMachine.class, machine, "mInputSlotCount", 2);
        set(MTEBasicMachine.class, machine, "mOutputItems", new ItemStack[2]);
        set(MTEBasicMachine.class, machine, "mMainFacing", ForgeDirection.NORTH);
        machine.mInventory[machine.getInputSlot()] = circuit;
        assertSame(machine, base.getMetaTileEntity());
        world.tiles.put((x + 1) + ",0,0", base);
        TileEntity own = new TileEntity() {

            @Override
            public void markDirty() {}
        };
        own.setWorldObj(world);
        own.xCoord = x;
        return provider(own, EnumSet.of(ForgeDirection.EAST), patterns);
    }

    private static IInterfaceViewable provider(TileEntity tile, EnumSet<ForgeDirection> faces, int used) {
        InventoryBasic inventory = new InventoryBasic("patterns", false, 4);
        for (int i = 0; i < used; i++) inventory.setInventorySlotContents(i, ToolBagTestItems.ordinary(1));
        return (IInterfaceViewable) Proxy.newProxyInstance(
            IInterfaceHost.class.getClassLoader(),
            new Class<?>[] { IInterfaceHost.class },
            (proxy, method, args) -> switch (method.getName()) {
            case "getPatterns" -> inventory;
            case "numSlots" -> 4;
            case "getTileEntity" -> tile;
            case "getTargets" -> faces;
            case "getSupportedStackTypes" -> new IAEStackType<?>[] { AEItemStackType.ITEM_STACK_TYPE,
                appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE };
            case "getLocation" -> new DimensionalCoord(tile);
            default -> throw new AssertionError(method.getName());
            });
    }

    private static IInterfaceViewable embeddedProvider(TileEntity tile) {
        IInterfaceViewable delegate = provider(tile, EnumSet.noneOf(ForgeDirection.class), 0);
        return (IInterfaceViewable) Proxy.newProxyInstance(
            IInterfaceViewable.class.getClassLoader(),
            new Class<?>[] { IInterfaceViewable.class },
            (proxy, method, args) -> method.invoke(delegate, args));
    }

    private static PatternRecipe recipe(RecipeMap<?> map, ItemStack catalyst) throws Exception {
        GTRecipe raw = allocate(GTRecipe.class);
        set(GTRecipe.class, raw, "metadataStorage", new gregtech.api.recipe.metadata.RecipeMetadataStorage());
        raw.mEUt = 120;
        raw.mInputs = new ItemStack[] { catalyst };
        raw.mInputChances = new int[] { 10000 };
        raw.mOutputs = new ItemStack[0];
        raw.mFluidInputs = new net.minecraftforge.fluids.FluidStack[0];
        raw.mFluidOutputs = new net.minecraftforge.fluids.FluidStack[0];
        java.lang.reflect.Constructor<PatternRecipe> constructor = PatternRecipe.class.getDeclaredConstructor(
            PatternRecipe.Kind.class,
            Object.class,
            RecipeMap.class,
            ItemStack.class,
            Object[].class,
            int.class);
        constructor.setAccessible(true);
        PatternRecipe recipe = constructor
            .newInstance(PatternRecipe.Kind.MACHINE, raw, map, ToolBagTestItems.ordinary(1), raw.mInputs, 0);
        recipe.inputs = new appeng.api.storage.data.IAEStack<?>[] { AEItemStack.create(ToolBagTestItems.ordinary(1)) };
        recipe.catalysts.add(catalyst);
        return recipe;
    }

    private static TestWorld world() throws Exception {
        TestWorld world = allocate(TestWorld.class);
        world.tiles = new HashMap<>();
        world.loaded = true;
        set(World.class, world, "loadedTileEntityList", new ArrayList<>());
        set(World.class, world, "provider", allocate(WorldProviderSurface.class));
        return world;
    }

    private static final class TestWorld extends World {

        Map<String, TileEntity> tiles;
        boolean loaded;
        int reads;

        TestWorld() {
            super(null, "test", (net.minecraft.world.WorldProvider) null, null, null);
        }

        @Override
        public boolean blockExists(int x, int y, int z) {
            return loaded;
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            assertTrue(loaded);
            reads++;
            return tiles.get(x + "," + y + "," + z);
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected int func_152379_p() {
            return 0;
        }

        @Override
        public Entity getEntityByID(int id) {
            return null;
        }
    }

    private static final class InventoryTile extends TileEntity implements net.minecraft.inventory.IInventory {

        private final InventoryBasic inventory = new InventoryBasic("other", false, 1);

        public int getSizeInventory() {
            return 1;
        }

        public ItemStack getStackInSlot(int slot) {
            return inventory.getStackInSlot(slot);
        }

        public ItemStack decrStackSize(int slot, int count) {
            return inventory.decrStackSize(slot, count);
        }

        public ItemStack getStackInSlotOnClosing(int slot) {
            return inventory.getStackInSlotOnClosing(slot);
        }

        public void setInventorySlotContents(int slot, ItemStack stack) {
            inventory.setInventorySlotContents(slot, stack);
        }

        public String getInventoryName() {
            return "other";
        }

        public boolean hasCustomInventoryName() {
            return false;
        }

        public int getInventoryStackLimit() {
            return 64;
        }

        public boolean isUseableByPlayer(net.minecraft.entity.player.EntityPlayer player) {
            return true;
        }

        public void openInventory() {}

        public void closeInventory() {}

        public boolean isItemValidForSlot(int slot, ItemStack stack) {
            return true;
        }
    }

    private static final class FluidTile extends TileEntity implements net.minecraftforge.fluids.IFluidHandler {

        public int fill(ForgeDirection side, net.minecraftforge.fluids.FluidStack fluid, boolean change) {
            throw new AssertionError("Discovery must not fill tanks");
        }

        public net.minecraftforge.fluids.FluidStack drain(ForgeDirection side,
            net.minecraftforge.fluids.FluidStack fluid, boolean change) {
            throw new AssertionError("Discovery must not drain tanks");
        }

        public net.minecraftforge.fluids.FluidStack drain(ForgeDirection side, int amount, boolean change) {
            throw new AssertionError("Discovery must not drain tanks");
        }

        public boolean canFill(ForgeDirection side, net.minecraftforge.fluids.Fluid fluid) {
            return fluid == net.minecraftforge.fluids.FluidRegistry.WATER;
        }

        public boolean canDrain(ForgeDirection side, net.minecraftforge.fluids.Fluid fluid) {
            return false;
        }

        public net.minecraftforge.fluids.FluidTankInfo[] getTankInfo(ForgeDirection side) {
            return new net.minecraftforge.fluids.FluidTankInfo[0];
        }
    }

    private static void set(Class<?> type, Object instance, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(instance, value);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field.get(null), type));
    }
}
