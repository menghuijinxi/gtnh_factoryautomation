package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.BeforeClass;
import org.junit.Test;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.item.MachineBlueprintItem;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

public class BlueprintDataTest {

    @BeforeClass
    public static void setup() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
    }

    @Test
    public void portableRoundTripKeepsCoordinatesConfigurationAndExactInventoryNbt() {
        ItemStack item = ToolBagTestItems.ordinary(1);
        item.setTagCompound(new NBTTagCompound());
        item.getTagCompound()
            .setString("pattern", "中文样板");
        NBTTagCompound settings = new NBTTagCompound();
        settings.setString("mode", "batch");
        settings.setTag("item", BlueprintState.writeItem(item));
        BlueprintData original = new BlueprintData(
            "精密组装机",
            Arrays.asList(
                new BlueprintData.Cell(new BlockPos(-2, 1, 3), "test:casing", 4, item, settings),
                new BlueprintData.Cell(new BlockPos(0, 0, 0), "minecraft:air", 0, null, new NBTTagCompound())),
            true);
        BlueprintData actual = BlueprintData.decode(original.encode());
        assertEquals(original.id, actual.id);
        assertEquals(original.name, actual.name);
        assertTrue(actual.machineCapture);
        assertEquals(
            original.cells.get(0)
                .write(),
            actual.cells.get(0)
                .write());
        assertTrue(
            actual.cells.get(1)
                .air());
    }

    @Test
    public void duplicateCoordinatesAndCorruptPayloadAreRejected() {
        BlueprintData.Cell cell = new BlueprintData.Cell(
            new BlockPos(0, 0, 0),
            "test:casing",
            0,
            ToolBagTestItems.ordinary(1),
            new NBTTagCompound());
        assertThrows(IllegalArgumentException.class, () -> new BlueprintData("duplicate", Arrays.asList(cell, cell)));
        assertThrows(RuntimeException.class, () -> BlueprintData.decode(new byte[] { 1, 2, 3 }));
        assertThrows(RuntimeException.class, () -> BlueprintData.decode(new byte[BlueprintData.MAX_BYTES + 1]));
    }

    @Test
    public void restoredBoundsIncludeAirAndMatchActualCenteredRotation() {
        BlueprintData original = new BlueprintData(
            "bounds",
            Arrays.asList(
                new BlueprintData.Cell(new BlockPos(-17, -25, 30), "minecraft:air", 0, null, new NBTTagCompound()),
                new BlueprintData.Cell(
                    new BlockPos(12, 70, -28),
                    "test:casing",
                    0,
                    ToolBagTestItems.ordinary(1),
                    new NBTTagCompound())));
        BlueprintData data = BlueprintData.decode(original.encode());
        for (int turns = -4; turns <= 8; turns++) {
            BlockPos a = data.rotatedPosition(data.cells.get(0).relative, turns);
            BlockPos b = data.rotatedPosition(data.cells.get(1).relative, turns);
            assertEquals(new BlockPos(Math.min(a.x, b.x), -25, Math.min(a.z, b.z)), data.rotatedMinimum(turns));
            assertEquals(new BlockPos(Math.max(a.x, b.x), 70, Math.max(a.z, b.z)), data.rotatedMaximum(turns));
        }
    }

    @Test
    public void clearingKeepsCaptureModeButRemovesBlueprintAndPendingSelection() {
        FactoryAutomation.blueprintTool = ToolBagTestItems.register(new MachineBlueprintItem());
        ItemStack tool = new ItemStack(FactoryAutomation.blueprintTool);
        NBTTagCompound settings = new NBTTagCompound();
        settings.setBoolean("region", true);
        BlueprintTool.write(tool, settings);
        BlueprintTool.save(
            tool,
            new BlueprintData(
                "test",
                Collections.singletonList(
                    new BlueprintData.Cell(new BlockPos(0, 0, 0), "minecraft:air", 0, null, new NBTTagCompound()))));
        BlueprintTool.start(tool, new BlockPos(1, 2, 3), 7);
        assertNotNull(BlueprintTool.read(tool));
        assertNull(BlueprintTool.start(tool, 0));
        BlueprintTool.clear(tool);
        assertNull(BlueprintTool.read(tool));
        assertNull(BlueprintTool.start(tool, 7));
        assertTrue(BlueprintTool.regionMode(tool));
    }

    @Test
    public void positiveLargePhysicalCountsSurviveTheVanillaSignedByteCount() {
        ItemStack item = ToolBagTestItems.ordinary(3000);
        assertEquals(3000, BlueprintState.readItem(BlueprintState.writeItem(item)).stackSize);
    }

    @Test
    public void gtnhExtendedBlockMetadataIsNotTruncatedToVanillaFourBits() {
        BlueprintData data = new BlueprintData(
            "frame",
            Collections.singletonList(
                new BlueprintData.Cell(
                    new BlockPos(0, 0, 0),
                    "gregtech:frame",
                    4105,
                    ToolBagTestItems.ordinary(1),
                    new NBTTagCompound())));
        assertEquals(4105, BlueprintData.decode(data.encode()).cells.get(0).meta);
        assertThrows(
            IllegalArgumentException.class,
            () -> new BlueprintData.Cell(
                new BlockPos(0, 0, 0),
                "test:bad",
                65536,
                ToolBagTestItems.ordinary(1),
                new NBTTagCompound()));
    }

    @Test
    public void referenceFacingSurvivesSaveAndOldBlueprintsRecoverControllerFacing() throws Exception {
        NBTTagCompound settings = new NBTTagCompound(), config = new NBTTagCompound();
        config.setByte("mFacing", (byte) 5);
        settings.setTag("config", config);
        BlueprintData data = new BlueprintData(
            "controller",
            Collections.singletonList(
                new BlueprintData.Cell(
                    new BlockPos(0, 0, 0),
                    "gregtech:machine",
                    0,
                    ToolBagTestItems.ordinary(1),
                    settings)),
            true,
            5);
        assertEquals(5, BlueprintData.decode(data.encode()).frontFacing);
        NBTTagCompound old = CompressedStreamTools
            .func_152457_a(data.encode(), new NBTSizeTracker(BlueprintData.MAX_EXPANDED_BYTES));
        old.removeTag("frontFacing");
        BlueprintData restored = BlueprintData.decode(CompressedStreamTools.compress(old));
        assertEquals(5, restored.frontFacing);
        assertEquals(
            2,
            BlueprintGeometry
                .facing(restored.frontFacing, BlueprintGeometry.rotationTowardPlayer(restored.frontFacing, 0, 0)));
    }

    @Test
    public void oldRegionBlueprintFindsControllerEvenWhenItsOriginIsACasing() throws Exception {
        NBTTagCompound settings = new NBTTagCompound(), config = new NBTTagCompound();
        config.setByte("mFacing", (byte) 4);
        config.setByte("eRotation", (byte) 0);
        settings.setTag("config", config);
        BlueprintData data = new BlueprintData(
            "region",
            Arrays.asList(
                new BlueprintData.Cell(
                    new BlockPos(0, 0, 0),
                    "test:casing",
                    0,
                    ToolBagTestItems.ordinary(1),
                    new NBTTagCompound()),
                new BlueprintData.Cell(
                    new BlockPos(1, 0, 0),
                    "gregtech:machine",
                    0,
                    ToolBagTestItems.ordinary(1),
                    settings)));
        NBTTagCompound old = CompressedStreamTools
            .func_152457_a(data.encode(), new NBTSizeTracker(BlueprintData.MAX_EXPANDED_BYTES));
        old.removeTag("frontFacing");
        assertEquals(4, BlueprintData.decode(CompressedStreamTools.compress(old)).frontFacing);
    }

    @Test
    public void savedBlueprintDerivesRotationCenterFromTheWholeRegionIncludingAir() {
        BlueprintData data = new BlueprintData(
            "region",
            Arrays.asList(
                new BlueprintData.Cell(
                    new BlockPos(-5, 0, -3),
                    "test:casing",
                    0,
                    ToolBagTestItems.ordinary(1),
                    new NBTTagCompound()),
                new BlueprintData.Cell(new BlockPos(3, 2, 1), "minecraft:air", 0, null, new NBTTagCompound())));
        BlueprintData restored = BlueprintData.decode(data.encode());
        BlockPos origin = new BlockPos(10, 64, 30);
        BlockPos original = data.cells.get(0).relative;
        assertEquals(new BlockPos(11, 64, 25), restored.place(original, origin, 1));
        assertEquals(new BlockPos(5, 64, 27), restored.place(original, origin, 4));
        for (int turns = 0; turns < 4; turns++)
            assertEquals(data.place(original, origin, turns), restored.place(original, origin, turns));
    }

    @Test
    public void chestCaptureStoresRealSlotsAndNeverCreatesItemsOnPreview() {
        net.minecraft.tileentity.TileEntityChest chest = new net.minecraft.tileentity.TileEntityChest();
        ItemStack item = ToolBagTestItems.ordinary(12);
        chest.setInventorySlotContents(2, item);
        NBTTagList groups = BlueprintState.inventories(chest);
        assertEquals(1, groups.tagCount());
        assertEquals(
            27,
            groups.getCompoundTagAt(0)
                .getTagList("slots", 10)
                .tagCount());
        NBTTagCompound settings = new NBTTagCompound();
        settings.setTag("inventories", groups);
        assertEquals(
            12,
            BlueprintState.contents(settings)
                .get(0).stackSize);
        assertEquals(12, chest.getStackInSlot(2).stackSize);
    }

    @Test
    public void fullSizeBlueprintSharesRepeatedDescriptionsAndKeepsEveryPosition() throws Exception {
        List<BlueprintData.Cell> cells = new ArrayList<>();
        NBTTagCompound settings = new NBTTagCompound();
        settings.setString("adapter", "gt");
        settings.setInteger("machine", 2000);
        ItemStack material = ToolBagTestItems.ordinary(1);
        for (BlockPos p : BlueprintGeometry.region(new BlockPos(0, 0, 0), new BlockPos(511, 31, 15)))
            cells.add(new BlueprintData.Cell(p, "gregtech:machine", 0, material, settings));
        BlueprintData original = new BlueprintData("大型机器", cells);
        byte[] bytes = original.encode();
        NBTTagCompound encoded = CompressedStreamTools
            .func_152457_a(bytes, new NBTSizeTracker(BlueprintData.MAX_EXPANDED_BYTES));
        assertEquals(2, encoded.getInteger("version"));
        assertEquals(
            1,
            encoded.getTagList("palette", 10)
                .tagCount());
        assertFalse(encoded.hasKey("cells"));
        assertTrue(bytes.length < BlueprintData.MAX_BYTES);
        BlueprintData restored = BlueprintData.decode(bytes);
        assertEquals(BlueprintGeometry.MAX_CELLS, restored.cells.size());
        assertEquals(
            original.cells.get(0)
                .write(),
            restored.cells.get(0)
                .write());
        assertEquals(
            original.cells.get(cells.size() - 1)
                .write(),
            restored.cellAt(new BlockPos(511, 31, 15))
                .write());
        restored.cells.get(0).settings.setInteger("machine", 3000);
        assertEquals(2000, restored.cells.get(1).settings.getInteger("machine"));
    }

    @Test
    public void legacyVersionOneBlueprintStillLoadsWithExactConfiguration() throws Exception {
        NBTTagCompound settings = new NBTTagCompound();
        settings.setString("customName", "中文配置");
        BlueprintData.Cell cell = new BlueprintData.Cell(
            new BlockPos(2, 1, -4),
            "test:block",
            5,
            ToolBagTestItems.ordinary(1),
            settings);
        NBTTagCompound legacy = new NBTTagCompound();
        legacy.setInteger("version", 1);
        legacy.setString("id", "old-blueprint");
        legacy.setString("name", "旧机器");
        NBTTagList cells = new NBTTagList();
        cells.appendTag(cell.write());
        legacy.setTag("cells", cells);
        BlueprintData restored = BlueprintData.decode(CompressedStreamTools.compress(legacy));
        assertEquals(
            cell.write(),
            restored.cells.get(0)
                .write());
        assertEquals("old-blueprint", restored.id);
    }

    @Test
    public void invalidPaletteIndicesIncompletePositionsAndDuplicatesAreRejected() throws Exception {
        BlueprintData data = new BlueprintData(
            "test",
            Collections.singletonList(
                new BlueprintData.Cell(
                    new BlockPos(0, 0, 0),
                    "test:block",
                    0,
                    ToolBagTestItems.ordinary(1),
                    new NBTTagCompound())));
        NBTTagCompound encoded = CompressedStreamTools
            .func_152457_a(data.encode(), new NBTSizeTracker(BlueprintData.MAX_EXPANDED_BYTES));
        for (int[] positions : new int[][] { { 0, 0, 0, 1 }, { 0, 0, 0, -1 }, { 0, 0, 0 },
            { 0, 0, 0, 0, 0, 0, 0, 0 } }) {
            encoded.setIntArray("positions", positions);
            byte[] invalid = CompressedStreamTools.compress(encoded);
            assertThrows(IllegalArgumentException.class, () -> BlueprintData.decode(invalid));
        }
    }

    @Test
    public void cachedItemReadDetectsReplacedPayloadAndClear() {
        FactoryAutomation.blueprintTool = ToolBagTestItems.register(new MachineBlueprintItem());
        ItemStack tool = new ItemStack(FactoryAutomation.blueprintTool);
        BlueprintData first = new BlueprintData(
            "first",
            Collections.singletonList(
                new BlueprintData.Cell(new BlockPos(0, 0, 0), "minecraft:air", 0, null, new NBTTagCompound())));
        BlueprintData second = new BlueprintData("second", first.cells);
        BlueprintTool.save(tool, first);
        assertSame(BlueprintTool.read(tool), BlueprintTool.read(tool));
        BlueprintTool.tag(tool)
            .setByteArray("data", second.encode());
        assertEquals(second.id, BlueprintTool.read(tool).id);
        BlueprintTool.clear(tool);
        assertNull(BlueprintTool.read(tool));
    }
}
