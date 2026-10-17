package dev.gtnh.factoryautomation.ae.pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.util.IInterfaceViewable;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.CommonMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.common.tileentities.machines.IDualInputHatch;

/** Real pinned BufferedDualInputHatch and native GT matching, without a game or either optional mod on production's classpath. */
public final class NativeProgrammingHatchProbe {

    public static void main(String[] args) throws Exception {
        assertMissing("com.Nxer.TwistSpaceTechnology.TwistSpaceTechnology");
        PatternTargetsTest.fixtures();
        try {
            World world = (World) fixture("world");
            MTEMultiBlockBase machine = (MTEMultiBlockBase) fixture("precise", 1, 2, 2);
            IInterfaceViewable provider = (IInterfaceViewable) fixture("multiblock", world, machine, null, 10);
            Class<?> hatchType = Class.forName("reobf.proghatches.gt.metatileentity.BufferedDualInputHatch");
            MTEHatchInputBus hatch = (MTEHatchInputBus) fixture("allocate", hatchType);
            Field tanks = hatchType.getField("mStoredFluid");
            tanks.set(hatch, Array.newInstance(tanks.getType().getComponentType(), 0));
            Object shared = fixture("allocate", Class.forName("reobf.proghatches.gt.metatileentity.DualInputHatch$OptioanlSharedContents"));
            hatchType.getField("shared").set(hatch, shared);
            List<ItemStack> extraCircuits = new ArrayList<>();
            shared.getClass().getField("circuitInv").set(shared, extraCircuits);
            int circuitSlot = hatch.getCircuitSlot();
            set(CommonMetaTileEntity.class, hatch, "mInventory", new ItemStack[circuitSlot + 1]);
            BaseMetaTileEntity input = (BaseMetaTileEntity) fixture("base", world, hatch, 11);
            set(BaseMetaTileEntity.class, input, "mFacing", ForgeDirection.WEST);
            machine.mInputBusses.clear();
            machine.mDualInputHatches.add((IDualInputHatch) hatch);
            Field tiles = world.getClass().getDeclaredField("tiles");
            tiles.setAccessible(true);
            ((Map<String, TileEntity>) tiles.get(world)).put("11,0,0", input);
            Item circuitItem = ToolBagTestItems.register(new Item().setHasSubtypes(true));
            ItemStack circuit = new ItemStack(circuitItem, 0, 3);
            hatch.mInventory[circuitSlot] = circuit;
            PatternRecipe recipe = (PatternRecipe) fixture("recipe", RecipeMaps.assemblerRecipes, circuit);
            assertEquals(0, ((IDualInputHatch) hatch).getSharedItems().length);
            assertEquals(1, PatternTargets.find(recipe, Collections.singletonList(provider)).size());
            hatch.mInventory[circuitSlot] = new ItemStack(circuitItem, 0, 4);
            assertEquals("pattern_target_catalyst_missing", PatternTargets.search(recipe, Collections.singletonList(provider)).failureCode());
            hatch.mInventory[circuitSlot] = null;
            assertEquals("pattern_target_catalyst_missing", PatternTargets.search(recipe, Collections.singletonList(provider)).failureCode());
            shared.getClass().getField("circuitUpgrades").setInt(shared, 1);
            extraCircuits.add(circuit);
            assertFalse(hatch.allowSelectCircuit());
            assertEquals(1, PatternTargets.find(recipe, Collections.singletonList(provider)).size());
            extraCircuits.clear();
            hatch.mInventory[circuitSlot] = circuit;
            assertEquals(1, PatternTargets.find(recipe, Collections.singletonList(provider)).size());
            ItemStack mold = ToolBagTestItems.ordinary(0);
            extraCircuits.add(mold);
            // Use a fresh recipe for the second catalyst.
            PatternRecipe both = (PatternRecipe) fixture("recipe", RecipeMaps.assemblerRecipes, mold);
            ((GTRecipe) both.nativeRecipe).mInputs = new ItemStack[] { circuit, mold };
            ((GTRecipe) both.nativeRecipe).mInputChances = new int[] { 10000, 10000 };
            both.catalysts.add(circuit);
            assertEquals(1, PatternTargets.find(both, Collections.singletonList(provider)).size());
            extraCircuits.clear();
            Field marks = shared.getClass().getDeclaredField("markedItems");
            marks.setAccessible(true);
            marks.set(shared, new ArrayList<>(Collections.singletonList(mold)));
            assertEquals("pattern_target_catalyst_missing", PatternTargets.search(both, Collections.singletonList(provider)).failureCode());
            assertSame(circuit, hatch.mInventory[circuitSlot]);
            assertEquals(0, circuit.stackSize);
            assertEquals(0, machine.mMaxProgresstime);
            assertNull(provider.getPatterns().getStackInSlot(0));
            Field broken = shared.getClass().getDeclaredField("broken");
            broken.setAccessible(true);
            assertFalse(broken.getBoolean(shared));
            hatchType.getField("shared").set(hatch, null);
            assertEquals(PatternTargetFailure.UNSUPPORTED.code, PatternTargets.search(recipe, Collections.singletonList(provider)).failureCode());
            PatternRecipe plain = (PatternRecipe) fixture("recipe", RecipeMaps.assemblerRecipes, circuit);
            plain.catalysts.clear();
            ((GTRecipe) plain.nativeRecipe).mInputs = new ItemStack[0];
            assertEquals(1, PatternTargets.find(plain, Collections.singletonList(provider)).size());
            List<String> report = new ArrayList<>();
            report.add("PASS: actual ProgrammableHatches 0.2.0p25 BufferedDualInputHatch, empty native shared list and local ghost circuit");
            report.add("PASS: missing circuit and wrong circuit number rejected");
            report.add("PASS: additional circuit/mold configuration and main circuit with selector hidden");
            report.add("PASS: ME stock marks are not accepted as configured catalysts; no pattern, input or processing state modified");
            report.add("PASS: TST absent from probe runtime classpath");
            report.add("PASS: unknown configuration rejected for catalyst recipes, ordinary recipes remain available");
            report.add("LIMIT: native classes in a simulated world, no full game crafting run");
            Files.createDirectories(Paths.get(System.getProperty("pattern.probe.output")).getParent());
            Files.write(Paths.get(System.getProperty("pattern.probe.output")), report, StandardCharsets.UTF_8);
            for (String line : report) System.out.println(line);
        } finally {
            PatternTargetsTest.restoreFixtures();
        }
    }

    private static void assertMissing(String name) throws Exception {
        try { Class.forName(name); fail("Optional mod must not be on the probe classpath: " + name); }
        catch (ClassNotFoundException expected) {}
    }

    private static Object fixture(String name, Object... args) throws Exception {
        for (Method method : PatternTargetsTest.class.getDeclaredMethods()) if (method.getName().equals(name)) {
            method.setAccessible(true);
            return method.invoke(null, args);
        }
        throw new NoSuchMethodException(name);
    }

    private static void set(Class<?> type, Object target, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
