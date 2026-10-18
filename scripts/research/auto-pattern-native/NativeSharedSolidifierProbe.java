package dev.gtnh.factoryautomation.ae.pattern;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.util.IInterfaceViewable;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.CommonMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTETieredMachineBlock;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.common.tileentities.machines.IDualInputHatch;

/** Exact TST 0.8.0-RC1.4 controller and UHV hatch in an isolated simulated world. */
public final class NativeSharedSolidifierProbe {

    private static final String HATCH = "com.Nxer.TwistSpaceTechnology.common.machine.singleBlock.hatch.GT_MetaTileEntity_Hatch_Solidify";
    private static final String CONTROLLER = "com.Nxer.TwistSpaceTechnology.common.machine.GT_TileEntity_PhysicalFormSwitcher";

    public static void main(String[] args) throws Exception {
        PatternTargetsTest.fixtures();
        try {
            fixture("initializeSolidifierMolds", (Object) new String[] { HATCH });
            World world = (World) fixture("world");
            MTEMultiBlockBase first = (MTEMultiBlockBase) fixture("allocate", Class.forName(CONTROLLER));
            MTEMultiBlockBase second = (MTEMultiBlockBase) fixture("allocate", Class.forName(CONTROLLER));
            fixture("multiblock", world, first, null, 10);
            TileEntity interfaceTile = new TileEntity() {
                @Override public void markDirty() {}
            };
            interfaceTile.setWorldObj(world);
            interfaceTile.xCoord = 10;
            IInterfaceViewable provider = (IInterfaceViewable) fixture("provider", interfaceTile, EnumSet.of(ForgeDirection.EAST), 0);
            fixture("multiblock", world, second, null, 20);
            power(world, first, 31);
            power(world, second, 41);
            MTEHatchInputBus hatch = (MTEHatchInputBus) fixture("allocate", Class.forName(HATCH));
            set(MTETieredMachineBlock.class, hatch, "mTier", (byte) 9);
            ItemStack mold = ToolBagTestItems.ordinary(0);
            set(CommonMetaTileEntity.class, hatch, "mInventory", new ItemStack[] { mold, null });
            set(hatch.getClass(), hatch, "mStoredFluid", new FluidStack[6]);
            set(hatch.getClass(), hatch, "mCapacityPer", 2048000);
            BaseMetaTileEntity input = (BaseMetaTileEntity) fixture("base", world, hatch, 11);
            set(BaseMetaTileEntity.class, input, "mFacing", ForgeDirection.WEST);
            Field tiles = world.getClass().getDeclaredField("tiles");
            tiles.setAccessible(true);
            ((Map<String, TileEntity>) tiles.get(world)).put("11,0,0", input);
            first.mInputBusses.clear();
            second.mInputBusses.clear();
            first.mDualInputHatches.add((IDualInputHatch) hatch);
            second.mDualInputHatches.add((IDualInputHatch) hatch);
            PatternRecipe recipe = (PatternRecipe) fixture("recipe", RecipeMaps.fluidSolidifierRecipes, mold);
            fixture("fluidOnly", recipe);
            assertEquals(0, ((IDualInputHatch) hatch).getSharedItems().length);
            assertEquals(1, PatternTargets.find(recipe, Collections.singletonList(provider)).size());
            PatternRecipe mixed = (PatternRecipe) fixture("recipe", RecipeMaps.fluidSolidifierRecipes, mold);
            fixture("fluidOnly", mixed);
            mixed.inputs = new appeng.api.storage.data.IAEStack<?>[] { mixed.inputs[0], appeng.util.item.AEItemStack.create(ToolBagTestItems.ordinary(1)) };
            IInterfaceViewable embedded = (IInterfaceViewable) fixture("embeddedProvider", input);
            assertEquals(1, PatternTargets.find(recipe, Collections.singletonList(embedded)).size());
            for (IInterfaceViewable candidate : new IInterfaceViewable[] { provider, embedded }) {
                PatternTargets.Search rejected = PatternTargets.search(mixed, Collections.singletonList(candidate));
                assertTrue("Actual TST solidifier must reject consumed item ingredients", rejected.targets.isEmpty());
                assertEquals(PatternTargetFailure.PATH.code, rejected.failureCode());
                assertNull(candidate.getPatterns().getStackInSlot(0));
            }
            PatternTargets.Target target = PatternTargets.find(recipe, Collections.singletonList(provider)).get(0);
            ItemStack encoded = ToolBagTestItems.ordinary(1);
            encoded.setTagCompound(new NBTTagCompound());
            AutoPatternService.installPrepared(Collections.singletonList(target), encoded, new AutoPatternService.Payment() {
                public boolean takeBlank() { return true; }
                public void returnBlank() { fail("Compatible shared solidifier must install its pattern"); }
            });
            assertNotNull(provider.getPatterns().getStackInSlot(0));
            set(MTEMultiBlockBase.class, second, "machineMode", 1);
            assertEquals(1, PatternTargets.find(recipe, Collections.singletonList(provider)).size());
            target.validate();
            set(MTEMultiBlockBase.class, first, "machineMode", 1);
            assertTrue(PatternTargets.find(recipe, Collections.singletonList(provider)).isEmpty());
            set(MTEMultiBlockBase.class, second, "machineMode", 0);
            target.validate();
            assertEquals(1, PatternTargets.find(recipe, Collections.singletonList(provider)).size());
            set(MTEMultiBlockBase.class, first, "machineMode", 0);
            set(MTEMultiBlockBase.class, second, "machineMode", 0);
            hatch.mInventory[0] = null;
            assertEquals("pattern_target_catalyst_missing", PatternTargets.search(recipe, Collections.singletonList(provider)).failureCode());
            hatch.mInventory[0] = mold;
            assertSame(mold, hatch.mInventory[0]);
            assertEquals(0, mold.stackSize);
            assertEquals(0, first.mMaxProgresstime);
            assertEquals(0, second.mMaxProgresstime);
            assertNull(((FluidStack[]) get(hatch, "mStoredFluid"))[0]);
            List<String> report = new ArrayList<>();
            report.add("PASS: two actual TST PhysicalFormSwitcher controllers in solidifier mode share one actual UHV solidifier hatch");
            report.add("PASS: ghost mold is read even though native shared items are empty and no fluid is preloaded");
            report.add("PASS: automatic service writes the pattern to the interface with compatible shared controllers");
            report.add("PASS: actual TST solidifier accepts fluid-only inputs and ghost molds; consumed item inputs rejected for external and embedded providers");
            report.add("PASS: one incompatible owner is allowed; either capable owner may accept; no capable owner and missing mold are rejected");
            report.add("PASS: no machine processing, fluid transfer or mold mutation");
            report.add("LIMIT: actual pinned native classes in a simulated world, no full game crafting run");
            Files.createDirectories(Paths.get(System.getProperty("pattern.probe.output")).getParent());
            Files.write(Paths.get(System.getProperty("pattern.probe.output")), report, StandardCharsets.UTF_8);
            for (String line : report) System.out.println(line);
        } finally {
            PatternTargetsTest.restoreFixtures();
        }
    }

    private static void power(World world, MTEMultiBlockBase machine, int x) throws Exception {
        set(machine.getClass(), machine, "glassTier", 12);
        set(MTEMultiBlockBase.class, machine, "mEnergyHatches", new ArrayList<>());
        set(machine.getClass(), machine, "mExoticEnergyHatches", new ArrayList<>());
        MTEHatchEnergy energy = (MTEHatchEnergy) fixture("allocate", MTEHatchEnergy.class);
        set(MTETieredMachineBlock.class, energy, "mTier", (byte) 9);
        fixture("base", world, energy, x);
        machine.mEnergyHatches.add(energy);
    }

    private static Object fixture(String name, Object... args) throws Exception {
        for (Method method : PatternTargetsTest.class.getDeclaredMethods()) if (method.getName().equals(name)) {
            method.setAccessible(true);
            return method.invoke(null, args);
        }
        throw new NoSuchMethodException(name);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        while (type != null) {
            try { Field f = type.getDeclaredField(name); f.setAccessible(true); return f; }
            catch (NoSuchFieldException ignored) { type = type.getSuperclass(); }
        }
        throw new NoSuchFieldException(name);
    }

    private static void set(Class<?> type, Object target, String name, Object value) throws Exception {
        field(type, name).set(target, value);
    }

    private static Object get(Object target, String name) throws Exception {
        return field(target.getClass(), name).get(target);
    }
}
