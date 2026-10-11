package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;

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
}
