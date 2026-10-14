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
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.CommonMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTETieredMachineBlock;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;

/** Actual native GT basic machines, a loaded world and real AE interface faces; no GL or game bootstrap. */
public class PatternTargetsTest {

    @BeforeClass
    public static void fixtures() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @AfterClass
    public static void restoreFixtures() throws Exception {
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
        TileEntity own = new TileEntity();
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

    private static PatternRecipe recipe(RecipeMap<?> map, ItemStack catalyst) throws Exception {
        GTRecipe raw = allocate(GTRecipe.class);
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
