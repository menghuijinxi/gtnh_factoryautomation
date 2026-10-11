package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.BeforeClass;
import org.junit.Test;

import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** Tests the exact copied-data contract inspected in the installed 0.2.0p25 jar, without loading that mod. */
public class BlueprintInputMirrorTest {

    private static final String TYPE = "reobf.proghatches.gt.metatileentity.DualInputHatchSlave";

    @BeforeClass
    public static void setup() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
    }

    @Test
    public void internalBindingSurvivesSaveAndUsesTheWholeBlueprintRotationCenter() {
        BlockPos captureOrigin = new BlockPos(-100, 64, 70);
        NBTTagCompound settings = settings(new BlockPos(-98, 65, 69), true);
        List<BlueprintData.Cell> cells = Arrays.asList(
            cell(new BlockPos(-3, 0, -1), settings),
            cell(new BlockPos(2, 1, -1), gt()),
            new BlueprintData.Cell(new BlockPos(3, 2, 2), "minecraft:air", 0, null, new NBTTagCompound()));
        BlueprintInputMirror.captureReferences(cells, captureOrigin);
        BlueprintData data = BlueprintData.decode(new BlueprintData("mirror", cells).encode());
        NBTTagCompound saved = (NBTTagCompound) data.cells.get(0).settings.copy();
        BlockPos placement = new BlockPos(40, 80, -60);
        for (int turns = 0; turns < 4; turns++) {
            BlueprintData.Cell target = BlueprintState.rotated(data.cells.get(0), turns);
            BlueprintInputMirror.relocate(target.settings, data, placement, turns);
            assertMaster(data.place(new BlockPos(2, 1, -1), placement, turns), target.settings);
            assertEquals(
                2,
                target.settings.getCompoundTag("copied")
                    .getInteger("reverseMode"));
            assertTrue(
                target.settings.getCompoundTag("copied")
                    .getBoolean("masterSet"));
        }
        assertEquals(saved, data.cells.get(0).settings);
        assertMaster(new BlockPos(-98, 65, 69), data.cells.get(0).settings);
    }

    @Test
    public void sourceOutsideBlueprintKeepsItsOriginalBindingAndMissingSourceIsAllowed() {
        BlockPos master = new BlockPos(1000, 63, -700);
        List<BlueprintData.Cell> cells = Arrays.asList(cell(new BlockPos(0, 0, 0), settings(master, true)));
        BlueprintInputMirror.captureReferences(cells, new BlockPos(0, 64, 0));
        BlueprintData data = new BlueprintData("external", cells);
        NBTTagCompound target = (NBTTagCompound) data.cells.get(0).settings.copy();
        BlueprintInputMirror.relocate(target, data, new BlockPos(30, 80, 20), 3);
        assertMaster(master, target);
        MirrorStub mirror = new MirrorStub(null);
        BlueprintInputMirror.reconnect(mirror, target);
        assertEquals(master, mirror.requested);
    }

    @Test
    public void unboundMirrorDoesNotAccidentallyBindToTheOrigin() {
        NBTTagCompound settings = settings(new BlockPos(0, 0, 0), false);
        List<BlueprintData.Cell> cells = Arrays
            .asList(cell(new BlockPos(0, 0, 0), settings), cell(new BlockPos(1, 0, 0), gt()));
        BlueprintInputMirror.captureReferences(cells, new BlockPos(0, 0, 0));
        BlueprintData data = new BlueprintData("unbound", cells);
        NBTTagCompound target = (NBTTagCompound) cells.get(0).settings.copy();
        BlueprintInputMirror.relocate(target, data, new BlockPos(40, 64, 0), 1);
        MirrorStub mirror = new MirrorStub(new Object());
        BlueprintInputMirror.reconnect(mirror, target);
        assertNull(mirror.requested);
        assertFalse(
            target.getCompoundTag("copied")
                .getBoolean("masterSet"));
    }

    @Test
    public void nativeReconnectRunsImmediatelyAndAnInternalMissingMasterRejectsPlacement() {
        NBTTagCompound settings = settings(new BlockPos(5, 64, 9), true);
        settings.setIntArray("inputMirrorMaster", new int[] { 1, 0, 0 });
        Object configuredMaster = new Object();
        MirrorStub mirror = new MirrorStub(configuredMaster);
        BlueprintInputMirror.reconnect(mirror, settings);
        assertSame(configuredMaster, mirror.linked);
        assertEquals(new BlockPos(5, 64, 9), mirror.requested);
        assertThrows(
            IllegalArgumentException.class,
            () -> BlueprintInputMirror.reconnect(new MirrorStub(null), settings));
    }

    @Test
    public void unsupportedCopiedTypesAreNotTreatedAsMirrors() {
        NBTTagCompound settings = settings(new BlockPos(5, 64, 9), true);
        settings.getCompoundTag("copied")
            .setString("type", "another.mod.InputMirror");
        settings.setIntArray("inputMirrorMaster", new int[] { 100, 0, 0 });
        BlueprintData data = new BlueprintData("other", Arrays.asList(cell(new BlockPos(0, 0, 0), settings)));
        BlueprintInputMirror.relocate(settings, data, new BlockPos(10, 64, 10), 2);
        BlueprintInputMirror.reconnect(new Object(), settings);
        assertMaster(new BlockPos(5, 64, 9), settings);
    }

    @Test
    public void malformedOrAbsentInternalTargetsAreRejected() {
        NBTTagCompound settings = settings(new BlockPos(5, 64, 9), true);
        BlueprintData data = new BlueprintData("invalid", Arrays.asList(cell(new BlockPos(0, 0, 0), settings)));
        settings.setIntArray("inputMirrorMaster", new int[] { 1, 0 });
        assertThrows(
            IllegalArgumentException.class,
            () -> BlueprintInputMirror.relocate(settings, data, new BlockPos(0, 64, 0), 0));
        settings.setIntArray("inputMirrorMaster", new int[] { 20, 0, 0 });
        assertThrows(
            IllegalArgumentException.class,
            () -> BlueprintInputMirror.relocate(settings, data, new BlockPos(0, 64, 0), 0));
        settings.getCompoundTag("copied")
            .removeTag("masterZ");
        assertThrows(
            IllegalArgumentException.class,
            () -> BlueprintInputMirror
                .captureReferences(Arrays.asList(cell(new BlockPos(0, 0, 0), settings)), new BlockPos(0, 64, 0)));
    }

    @Test
    public void restoredValidationChecksTheBindingAndReverseModeBeyondInventory() {
        NBTTagCompound expected = settings(new BlockPos(5, 64, 9), true);
        NBTTagCompound actual = (NBTTagCompound) expected.copy();
        assertTrue(BlueprintState.restored(cell(new BlockPos(0, 0, 0), expected), cell(new BlockPos(0, 0, 0), actual)));
        actual.getCompoundTag("copied")
            .setInteger("masterX", 6);
        assertFalse(
            BlueprintState.restored(cell(new BlockPos(0, 0, 0), expected), cell(new BlockPos(0, 0, 0), actual)));
        actual = (NBTTagCompound) expected.copy();
        actual.getCompoundTag("copied")
            .setInteger("reverseMode", 0);
        assertFalse(
            BlueprintState.restored(cell(new BlockPos(0, 0, 0), expected), cell(new BlockPos(0, 0, 0), actual)));
    }

    private static NBTTagCompound settings(BlockPos master, boolean bound) {
        NBTTagCompound settings = gt(), copied = new NBTTagCompound();
        copied.setString("type", TYPE);
        copied.setInteger("masterX", master.x);
        copied.setInteger("masterY", master.y);
        copied.setInteger("masterZ", master.z);
        copied.setBoolean("masterSet", bound);
        copied.setInteger("reverseMode", 2);
        settings.setTag("copied", copied);
        return settings;
    }

    private static NBTTagCompound gt() {
        NBTTagCompound settings = new NBTTagCompound();
        settings.setString("adapter", "gt");
        settings.setInteger("machine", 22000);
        return settings;
    }

    private static BlueprintData.Cell cell(BlockPos position, NBTTagCompound settings) {
        return new BlueprintData.Cell(position, "gregtech:machine", 0, ToolBagTestItems.ordinary(1), settings);
    }

    private static void assertMaster(BlockPos expected, NBTTagCompound settings) {
        NBTTagCompound copied = settings.getCompoundTag("copied");
        assertEquals(expected.x, copied.getInteger("masterX"));
        assertEquals(expected.y, copied.getInteger("masterY"));
        assertEquals(expected.z, copied.getInteger("masterZ"));
    }

    public static final class MirrorStub {

        final Object master;
        BlockPos requested;
        Object linked;

        MirrorStub(Object master) {
            this.master = master;
        }

        public Object trySetMasterFromCoord(int x, int y, int z) {
            requested = new BlockPos(x, y, z);
            linked = master;
            return master;
        }
    }
}
