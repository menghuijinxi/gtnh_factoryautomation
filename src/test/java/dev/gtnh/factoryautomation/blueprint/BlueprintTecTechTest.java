package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import com.gtnewhorizon.structurelib.StructureLib;

import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleAssembler.TileEntityModuleAssemblerT1;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleAssembler.TileEntityModuleAssemblerT2;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleAssembler.TileEntityModuleAssemblerT3;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleBase;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleMiner.TileEntityModuleMinerT1;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleMiner.TileEntityModuleMinerT2;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleMiner.TileEntityModuleMinerT3;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModulePump.TileEntityModulePumpT1;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModulePump.TileEntityModulePumpT2;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModulePump.TileEntityModulePumpT3;
import tectech.thing.metaTileEntity.multi.base.parameter.CompositeParameter;
import tectech.thing.metaTileEntity.multi.base.parameter.IParametrized;
import tectech.thing.metaTileEntity.multi.base.parameter.IntegerParameter;
import tectech.thing.metaTileEntity.multi.base.parameter.Parameter;

public class BlueprintTecTechTest {

    private static Block previousCasings, previousHint;
    private static Field hint;
    private static String previousThread;

    @BeforeClass
    public static void setup() throws Exception {
        BlueprintPlacementTest.setup();
        previousCasings = GregTechAPI.sBlockCasingsSE;
        hint = StructureLib.class.getDeclaredField("blockHint");
        hint.setAccessible(true);
        previousHint = (Block) hint.get(null);
        Field casing = BlueprintPlacementTest.class.getDeclaredField("casing");
        casing.setAccessible(true);
        GregTechAPI.sBlockCasingsSE = (Block) casing.get(null);
        hint.set(null, GregTechAPI.sBlockCasingsSE);
        previousThread = Thread.currentThread()
            .getName();
        Thread.currentThread()
            .setName("Server thread");
    }

    @AfterClass
    public static void cleanup() throws Exception {
        GregTechAPI.sBlockCasingsSE = previousCasings;
        hint.set(null, previousHint);
        Thread.currentThread()
            .setName(previousThread);
        BlueprintPlacementTest.cleanup();
    }

    @Test
    public void allNineNativeModuleVariantsRoundTripPlayerParameters() throws Exception {
        List<TileEntityModuleBase> modules = Arrays.asList(
            new TileEntityModuleAssemblerT1("test_a1"),
            new TileEntityModuleAssemblerT2("test_a2"),
            new TileEntityModuleAssemblerT3("test_a3"),
            new TileEntityModuleMinerT1("test_m1"),
            new TileEntityModuleMinerT2("test_m2"),
            new TileEntityModuleMinerT3("test_m3"),
            new TileEntityModulePumpT1("test_p1"),
            new TileEntityModulePumpT2("test_p2"),
            new TileEntityModulePumpT3("test_p3"));
        for (TileEntityModuleBase module : modules) {
            setInputs(((IParametrized) module).getParameters());
            NBTTagCompound wanted = capture(module);
            assertFalse(
                wanted.getCompoundTag("parameters")
                    .hasNoTags());
            TileEntityModuleBase copy = (TileEntityModuleBase) module.newMetaEntity(null);
            attach(copy);
            NBTTagCompound nativeSave = new NBTTagCompound();
            copy.saveNBTData(nativeSave);
            BlueprintState.merge(wanted, nativeSave);
            copy.loadNBTData(nativeSave);
            assertEquals(
                module.getClass()
                    .getName(),
                wanted,
                capture(copy));
            assertFalse(copy.isConnected());
        }
    }

    @Test
    public void minerCopiesGhostFilterAndModeButOmitsScanCursorAndReadings() throws Exception {
        TileEntityModuleMinerT1 miner = new TileEntityModuleMinerT1("test_filter");
        miner.isWhitelisted = true;
        ItemStack filter = ToolBagTestItems.ordinary(1);
        miner.filterInventory.setStackInSlot(3, filter);
        NBTTagCompound wanted = capture(miner);
        assertTrue(wanted.getBoolean("isWhitelisted"));
        assertFalse(
            wanted.getCompoundTag("parameters")
                .hasKey("cycleDistance"));
        assertFalse(wanted.hasKey("eParamsOutD"));
        TileEntityModuleMinerT1 copy = new TileEntityModuleMinerT1("test_copy");
        attach(copy);
        copy.loadNBTData(wanted);
        assertTrue(copy.isWhitelisted);
        assertTrue(ItemStack.areItemStacksEqual(filter, copy.filterInventory.getStackInSlot(3)));
    }

    @Test
    public void verificationRejectsLostNestedPumpSettingsAndMinerFilters() {
        NBTTagCompound wanted = capture(new TileEntityModulePumpT3("test_verify"));
        NBTTagCompound expected = new NBTTagCompound(), actual = new NBTTagCompound();
        expected.setTag("config", wanted);
        actual.setTag("config", wanted.copy());
        assertTrue(BlueprintTecTech.restored(expected, actual));
        actual.getCompoundTag("config")
            .getCompoundTag("parameters")
            .getCompoundTag("recipe0")
            .setInteger("gasType", 42);
        assertFalse(BlueprintTecTech.restored(expected, actual));
        wanted = capture(new TileEntityModuleMinerT1("test_verify_filter"));
        expected.setTag("config", wanted);
        actual.setTag("config", wanted.copy());
        actual.getCompoundTag("config")
            .removeTag("filter");
        assertFalse(BlueprintTecTech.restored(expected, actual));
    }

    @Test
    public void verificationRejectsMissingOrChangedElevatorExtensionSwitch() {
        NBTTagCompound expected = new NBTTagCompound(), actual = new NBTTagCompound();
        NBTTagCompound config = new NBTTagCompound();
        config.setBoolean("isExtensionEnabled", true);
        expected.setTag("config", config.copy());
        assertFalse(BlueprintTecTech.restored(expected, actual));
        actual.setTag("config", config.copy());
        assertTrue(BlueprintTecTech.restored(expected, actual));
        actual.getCompoundTag("config")
            .setBoolean("isExtensionEnabled", false);
        assertFalse(BlueprintTecTech.restored(expected, actual));
        expected.removeTag("config");
        assertTrue(BlueprintTecTech.restored(expected, actual));
    }

    @Test
    public void legacyBlueprintDoesNotRequireNewParameterFields() {
        NBTTagCompound expected = new NBTTagCompound(), actual = new NBTTagCompound();
        NBTTagCompound config = new NBTTagCompound();
        config.setBoolean("ePass", true);
        expected.setTag("config", config.copy());
        config.setTag("parameters", new NBTTagCompound());
        actual.setTag("config", config);
        assertTrue(BlueprintTecTech.restored(expected, actual));
        config.setBoolean("ePass", false);
        assertFalse(BlueprintTecTech.restored(expected, actual));
    }

    private static NBTTagCompound capture(TileEntityModuleBase module) {
        NBTTagCompound saved = new NBTTagCompound(), config = new NBTTagCompound();
        module.saveNBTData(saved);
        BlueprintTecTech.capture(module, saved, config);
        return config;
    }

    private static void setInputs(Iterable<Parameter<?, ?>> parameters) {
        for (Parameter<?, ?> parameter : parameters) {
            if (!parameter.shouldShowInGui()) continue;
            if (parameter instanceof CompositeParameter composite) setInputs(composite.getValue());
            else if (parameter instanceof IntegerParameter integer) integer.setValue(2);
        }
    }

    private static void attach(TileEntityModuleBase module) throws Exception {
        Field singleton = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        module
            .setBaseMetaTileEntity((TestTile) ((sun.misc.Unsafe) singleton.get(null)).allocateInstance(TestTile.class));
    }

    public static final class TestTile extends BaseMetaTileEntity {

        @Override
        public ForgeDirection getFrontFacing() {
            return ForgeDirection.NORTH;
        }
    }
}
