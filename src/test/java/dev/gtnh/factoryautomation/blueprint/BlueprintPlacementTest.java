package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBeacon;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.gtnewhorizon.gtnhlib.util.CoordinatePacker;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.structure.StructureUtility;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventBus;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.gui.ContainerBlueprint;
import dev.gtnh.factoryautomation.gui.UpgradeGuiHandler;
import dev.gtnh.factoryautomation.item.MachineBlueprintItem;
import dev.gtnh.factoryautomation.network.BlueprintNetwork;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.blocks.BlockFrameBox;
import gregtech.common.blocks.BlockLaser;
import gregtech.common.blocks.ItemFrames;
import gregtech.common.tileentities.render.RenderingTileEntityLaser;
import thaumcraft.common.blocks.BlockCosmeticOpaque;
import thaumcraft.common.blocks.BlockStoneDevice;
import thaumcraft.common.tiles.TileInfusionMatrix;
import thaumcraft.common.tiles.TileNodeConverter;
import thaumcraft.common.tiles.TileNodeStabilizer;
import thaumcraft.common.tiles.TileOwned;
import thaumcraft.common.tiles.TilePedestal;

/** Exercise the actual placement transaction against a bounded in-memory world, including native inventories. */
public class BlueprintPlacementTest {

    @ClassRule
    public static final TemporaryFolder NATIVE_HOME = new TemporaryFolder();

    private static Loader previousLoader;
    private static EventBus previousBus;
    private static Item previousDiamond;
    private static final Map<String, Object> seededBlocks = new HashMap<>();
    private static TestBlock casing;
    private static TestBlock other;
    private static TestBlock chest;
    private static TestBlock workingChest;
    private static BlockLaser laserPlate;
    private static BlockCosmeticOpaque wardedGlass;
    private static BlockStoneDevice stoneDevice;
    private static BlockBeacon beacon;
    private static final Map<Class<?>, String> registeredStructureTiles = new HashMap<>();
    private static boolean registeredLaserTile;
    private static boolean registeredExpandingChest;
    private static int nextId = 3900;

    @BeforeClass
    public static void setup() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
        if (Blocks.air == null) {
            TestBlock air = register("minecraft:air", new TestBlock(Material.air, false), 0);
            setStatic(Blocks.class, "air", air);
        }
        casing = register("blueprint_test:casing", new TestBlock(Material.wood, false), nextId++);
        other = register("blueprint_test:other", new TestBlock(Material.wood, false), nextId++);
        chest = register("blueprint_test:chest", new TestBlock(Material.wood, true), nextId++);
        workingChest = register("blueprint_test:working_chest", new TestBlock(Material.wood, true) {

            @Override
            public TileEntity createTileEntity(World world, int meta) {
                return new WorkingChest();
            }
        }, nextId++);
        Method workMapping = TileEntity.class.getDeclaredMethod("addMapping", Class.class, String.class);
        workMapping.setAccessible(true);
        workMapping.invoke(null, WorkingChest.class, "blueprint_test:working_chest");
        if (!((Map<?, ?>) field(TileEntity.class, "classToNameMap").get(null)).containsKey(ExpandingChest.class)) {
            Method mapping = TileEntity.class.getDeclaredMethod("addMapping", Class.class, String.class);
            mapping.setAccessible(true);
            mapping.invoke(null, ExpandingChest.class, "blueprint_test:expanding_chest");
            registeredExpandingChest = true;
        }
        // Skip the native block constructor's GameRegistry calls, but use its real tile factory and block methods.
        laserPlate = allocate(BlockLaser.class);
        field(Block.class, "blockMaterial").set(laserPlate, Material.iron);
        field(Block.class, "isTileProvider").setBoolean(laserPlate, true);
        field(Block.class, "delegate").set(
            laserPlate,
            Block.blockRegistry.getClass()
                .getMethod("getDelegate", Object.class, Class.class)
                .invoke(Block.blockRegistry, laserPlate, Block.class));
        register("blueprint_test:laser_plate", laserPlate, nextId++);
        if (!((Map<?, ?>) field(TileEntity.class, "classToNameMap").get(null))
            .containsKey(RenderingTileEntityLaser.class)) {
            Method mapping = TileEntity.class.getDeclaredMethod("addMapping", Class.class, String.class);
            mapping.setAccessible(true);
            mapping.invoke(null, RenderingTileEntityLaser.class, "blueprint_test:laser_tile");
            registeredLaserTile = true;
        }
        wardedGlass = structureBlock("blueprint_test:warded_glass", BlockCosmeticOpaque.class, Material.glass);
        stoneDevice = structureBlock("blueprint_test:stone_device", BlockStoneDevice.class, Material.rock);
        beacon = structureBlock("blueprint_test:beacon", BlockBeacon.class, Material.glass);
        seededBlocks.put("beacon", Blocks.beacon);
        setStatic(Blocks.class, "beacon", beacon);
        for (Class<?> type : new Class<?>[] { TileOwned.class, TilePedestal.class, TileInfusionMatrix.class,
            TileNodeStabilizer.class, TileNodeConverter.class }) {
            if (((Map<?, ?>) field(TileEntity.class, "classToNameMap").get(null)).containsKey(type)) continue;
            String name = "blueprint_test:" + type.getSimpleName();
            Method mapping = TileEntity.class.getDeclaredMethod("addMapping", Class.class, String.class);
            mapping.setAccessible(true);
            mapping.invoke(null, type, name);
            registeredStructureTiles.put(type, name);
        }
        // Forge's native BreakEvent initializes vanilla tool sets. Seed their block references without a game
        // bootstrap.
        for (Field vanilla : Blocks.class.getDeclaredFields()) {
            if (vanilla.getType() == Block.class && vanilla.get(null) == null) {
                seededBlocks.put(vanilla.getName(), null);
                setStatic(Blocks.class, vanilla.getName(), casing);
            }
        }
        for (Class<?> tool : new Class<?>[] { net.minecraft.item.ItemPickaxe.class, net.minecraft.item.ItemSpade.class,
            net.minecraft.item.ItemAxe.class }) {
            for (Field member : tool.getDeclaredFields()) if (java.util.Set.class.isAssignableFrom(member.getType())) {
                member.setAccessible(true);
                ((java.util.Set<?>) member.get(null)).remove(null);
            }
        }
        Field loaderField = field(Loader.class, "instance");
        previousLoader = (Loader) loaderField.get(null);
        Loader loader = allocate(Loader.class);
        field(Loader.class, "namedMods").set(loader, Collections.emptyMap());
        loaderField.set(null, loader);
        Field bus = field(FMLCommonHandler.class, "eventBus");
        previousBus = (EventBus) bus.get(FMLCommonHandler.instance());
        bus.set(FMLCommonHandler.instance(), new EventBus() {

            @Override
            public void register(Object target) {}
        });
        previousDiamond = Items.diamond;
        setDiamond(previousDiamond == null ? new Item() : previousDiamond);
    }

    @AfterClass
    public static void cleanup() throws Exception {
        BlueprintUndo.clear();
        ((Map<?, ?>) field(TileEntity.class, "classToNameMap").get(null)).remove(WorkingChest.class);
        ((Map<?, ?>) field(TileEntity.class, "nameToClassMap").get(null)).remove("blueprint_test:working_chest");
        field(Loader.class, "instance").set(null, previousLoader);
        field(FMLCommonHandler.class, "eventBus").set(FMLCommonHandler.instance(), previousBus);
        setDiamond(previousDiamond);
        for (Map.Entry<String, Object> entry : seededBlocks.entrySet())
            setStatic(Blocks.class, entry.getKey(), entry.getValue());
        if (registeredLaserTile) {
            ((Map<?, ?>) field(TileEntity.class, "classToNameMap").get(null)).remove(RenderingTileEntityLaser.class);
            ((Map<?, ?>) field(TileEntity.class, "nameToClassMap").get(null)).remove("blueprint_test:laser_tile");
        }
        if (registeredExpandingChest) {
            ((Map<?, ?>) field(TileEntity.class, "classToNameMap").get(null)).remove(ExpandingChest.class);
            ((Map<?, ?>) field(TileEntity.class, "nameToClassMap").get(null)).remove("blueprint_test:expanding_chest");
        }
        for (Map.Entry<Class<?>, String> entry : registeredStructureTiles.entrySet()) {
            ((Map<?, ?>) field(TileEntity.class, "classToNameMap").get(null)).remove(entry.getKey());
            ((Map<?, ?>) field(TileEntity.class, "nameToClassMap").get(null)).remove(entry.getValue());
        }
    }

    @Test
    public void regionCapturesInclusiveAirAndAttachedChestWithoutRemovingItsContents() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos first = new BlockPos(3, 64, 2), last = new BlockPos(1, 65, 2);
        fixture.world.setBlock(1, 64, 2, casing, 0, 2);
        fixture.world.setBlock(3, 65, 2, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(3, 65, 2);
        inventory.setInventorySlotContents(1, ToolBagTestItems.ordinary(4));
        BlueprintData data = BlueprintCapture.region(fixture.player, first, last);
        assertEquals(6, data.cells.size());
        assertFalse(data.machineCapture);
        assertEquals(4, inventory.getStackInSlot(1).stackSize);
        assertEquals(
            4,
            data.cells.stream()
                .filter(BlueprintData.Cell::air)
                .count());
        assertEquals(new BlockPos(-2, 0, 0), data.cells.get(0).relative);
    }

    @Test
    public void neiWardedGlassPlacementUsesTheNativeOwnerAndPassesVerification() throws Exception {
        Fixture fixture = new Fixture();
        field(EntityPlayer.class, "field_146106_i")
            .set(fixture.player, new com.mojang.authlib.GameProfile(fixture.player.getUniqueID(), "BlueprintOwner"));
        Item item = Item.getItemFromBlock(wardedGlass);
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(item, 2, 2));
        BlockPos target = new BlockPos(25, 11, 71);
        BlueprintData.Cell glass = new BlueprintData.Cell(
            new BlockPos(0, 0, 0),
            Block.blockRegistry.getNameForObject(wardedGlass),
            2,
            new ItemStack(item, 1, 2),
            new NBTTagCompound());
        BlueprintPlacement.Result result = BlueprintPlacement
            .execute(fixture.player, new BlueprintPlan(fixture.player, data(glass), target, 0));
        assertTrue(result.complete);
        assertEquals(1, result.placed);
        assertSame(wardedGlass, fixture.world.getBlock(target.x, target.y, target.z));
        assertEquals(2, fixture.world.getBlockMetadata(target.x, target.y, target.z));
        TileOwned tile = (TileOwned) fixture.world.getTileEntity(target.x, target.y, target.z);
        assertEquals("BlueprintOwner", tile.owner);
        assertTrue(tile.accessList.isEmpty());
        assertFalse(tile.safeToRemove);
        assertEquals(1, count(fixture.player, item));
        BlueprintData captured = BlueprintCapture.region(fixture.player, target, target);
        assertEquals(1, captured.cells.size());
        assertTrue(
            BlueprintState.contents(captured.cells.get(0).settings)
                .isEmpty());
    }

    @Test
    public void neiMatrixComponentsPassNativePlacementVerificationTogether() throws Exception {
        Fixture fixture = new Fixture();
        ArrayList<BlueprintData.Cell> cells = new ArrayList<>();
        Method validate = BlueprintImport.class.getDeclaredMethod("validateCell", BlueprintData.Cell.class);
        validate.setAccessible(true);
        int[] variants = { 1, 2, 10, 11, 0 };
        for (int i = 0; i < variants.length; i++) {
            Block block = i == variants.length - 1 ? beacon : stoneDevice;
            ItemStack material = new ItemStack(Item.getItemFromBlock(block), 1, variants[i]);
            fixture.player.inventory.setInventorySlotContents(i, material.copy());
            cells.add(
                (BlueprintData.Cell) validate.invoke(
                    null,
                    new BlueprintData.Cell(
                        new BlockPos(i, 0, 0),
                        Block.blockRegistry.getNameForObject(block),
                        variants[i],
                        material,
                        new NBTTagCompound())));
        }
        BlueprintData imported = data(cells.toArray(new BlueprintData.Cell[0]));
        BlockPos target = new BlockPos(25, 11, 71);
        BlueprintPlacement.Result result = BlueprintPlacement
            .execute(fixture.player, new BlueprintPlan(fixture.player, imported, target, 0));
        assertTrue(result.complete);
        assertEquals(variants.length, result.placed);
        for (int i = 0; i < variants.length; i++) {
            BlockPos position = new BlockPos(target.x + i, target.y, target.z);
            BlueprintData.Cell actual = BlueprintState.capture(fixture.world, position, position, fixture.player);
            assertEquals(variants[i], actual.meta);
            assertEquals("structureTile", actual.settings.getString("adapter"));
            assertTrue(
                BlueprintState.contents(actual.settings)
                    .isEmpty());
            assertEquals(0, count(fixture.player, cells.get(i).material.getItem()));
        }
    }

    @Test
    public void wardedGlassCopiesAccessWithoutCopyingRemovalStateAndRetainsNativeOwnership() throws Exception {
        Fixture fixture = new Fixture();
        field(EntityPlayer.class, "field_146106_i")
            .set(fixture.player, new com.mojang.authlib.GameProfile(fixture.player.getUniqueID(), "BlueprintOwner"));
        BlockPos source = new BlockPos(0, 64, 0), target = new BlockPos(1, 64, 0);
        fixture.world.setBlock(source.x, source.y, source.z, wardedGlass, 2, 2);
        TileOwned original = (TileOwned) fixture.world.getTileEntity(source.x, source.y, source.z);
        original.owner = "BlueprintOwner";
        original.accessList.add("TrustedPlayer");
        original.safeToRemove = true;
        BlueprintData captured = BlueprintData.decode(
            BlueprintCapture.region(fixture.player, source, source)
                .encode());
        assertFalse(captured.cells.get(0).settings.hasKey("safeToRemove"));
        Item item = Item.getItemFromBlock(wardedGlass);
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(item, 2, 2));
        BlueprintPlacement.execute(fixture.player, new BlueprintPlan(fixture.player, captured, target, 0));
        TileOwned placed = (TileOwned) fixture.world.getTileEntity(target.x, target.y, target.z);
        assertEquals("BlueprintOwner", placed.owner);
        assertEquals(original.accessList, placed.accessList);
        assertFalse(placed.safeToRemove);
        assertTrue(original.safeToRemove);
        NBTTagCompound changed = (NBTTagCompound) captured.cells.get(0).settings.copy();
        changed.getCompoundTag("config")
            .setTag("access", new net.minecraft.nbt.NBTTagList());
        assertFalse(BlueprintStructureTiles.restored(changed, captured.cells.get(0).settings));
        BlueprintData emptyNei = data(
            new BlueprintData.Cell(
                new BlockPos(0, 0, 0),
                Block.blockRegistry.getNameForObject(wardedGlass),
                2,
                new ItemStack(item, 1, 2),
                new NBTTagCompound()));
        BlueprintPlan retained = new BlueprintPlan(fixture.player, emptyNei, target, 0);
        assertEquals(1, retained.kept);
        BlueprintPlacement.execute(fixture.player, retained);
        assertSame(placed, fixture.world.getTileEntity(target.x, target.y, target.z));
        assertEquals(original.accessList, placed.accessList);
        assertEquals(1, count(fixture.player, item));
    }

    @Test
    public void foreignOwnershipAndOwnedTilesOnOtherBlocksAreRejectedWithoutTakingMaterials() throws Exception {
        Fixture fixture = new Fixture();
        field(EntityPlayer.class, "field_146106_i")
            .set(fixture.player, new com.mojang.authlib.GameProfile(fixture.player.getUniqueID(), "BlueprintOwner"));
        BlockPos target = new BlockPos(0, 64, 0);
        fixture.world.setBlock(target.x, target.y, target.z, wardedGlass, 2, 2);
        TileOwned original = (TileOwned) fixture.world.getTileEntity(target.x, target.y, target.z);
        original.owner = "OtherPlayer";
        original.accessList.add("BlueprintOwner");
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 2));
        IllegalArgumentException denied = assertThrows(
            IllegalArgumentException.class,
            () -> new BlueprintPlan(fixture.player, data(cell(casing, 0)), target, 0));
        assertTrue(
            denied.getMessage()
                .contains("permission"));
        assertEquals("OtherPlayer", original.owner);
        assertEquals(2, count(fixture.player, Item.getItemFromBlock(casing)));
        fixture.world.setBlock(target.x, target.y, target.z, casing, 2, 2);
        fixture.world.setTileEntity(target.x, target.y, target.z, original);
        assertThrows(
            BlueprintFailure.class,
            () -> BlueprintState.capture(fixture.world, target, target, fixture.player));
    }

    @Test
    public void activeOrConfiguredMatrixComponentsRemainUnsupportedWithoutChangingTheirState() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos position = new BlockPos(0, 64, 0);
        fixture.world.setBlock(position.x, position.y, position.z, stoneDevice, 2, 2);
        TileInfusionMatrix matrix = (TileInfusionMatrix) fixture.world
            .getTileEntity(position.x, position.y, position.z);
        matrix.active = true;
        matrix.crafting = true;
        NBTTagCompound matrixState = BlueprintState.full(matrix);
        assertThrows(
            BlueprintFailure.class,
            () -> BlueprintState.capture(fixture.world, position, position, fixture.player));
        assertEquals(matrixState, BlueprintState.full(matrix));
        fixture.world.setBlock(position.x, position.y, position.z, stoneDevice, 1, 2);
        TilePedestal pedestal = (TilePedestal) fixture.world.getTileEntity(position.x, position.y, position.z);
        pedestal.setInventorySlotContents(0, ToolBagTestItems.ordinary(1));
        assertThrows(
            BlueprintFailure.class,
            () -> BlueprintState.capture(fixture.world, position, position, fixture.player));
        assertNotNull(pedestal.getStackInSlot(0));
        fixture.world.setBlock(position.x, position.y, position.z, stoneDevice, 11, 2);
        TileNodeConverter converter = (TileNodeConverter) fixture.world
            .getTileEntity(position.x, position.y, position.z);
        converter.count = 500;
        converter.status = 1;
        assertThrows(
            BlueprintFailure.class,
            () -> BlueprintState.capture(fixture.world, position, position, fixture.player));
        assertEquals(500, converter.count);
    }

    @Test
    public void laterPlacementFailureRemovesWardedGlassAndRefundsItsMaterial() throws Exception {
        Fixture fixture = new Fixture();
        field(EntityPlayer.class, "field_146106_i")
            .set(fixture.player, new com.mojang.authlib.GameProfile(fixture.player.getUniqueID(), "BlueprintOwner"));
        Item glassItem = Item.getItemFromBlock(wardedGlass), casingItem = Item.getItemFromBlock(casing);
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(glassItem, 1, 2));
        fixture.player.inventory.setInventorySlotContents(1, new ItemStack(casingItem, 1));
        BlueprintData layout = data(
            new BlueprintData.Cell(
                new BlockPos(0, 0, 0),
                Block.blockRegistry.getNameForObject(wardedGlass),
                2,
                new ItemStack(glassItem, 1, 2),
                new NBTTagCompound()),
            cell(casing, 1));
        BlockPos target = new BlockPos(0, 64, 0);
        fixture.world.fail = new BlockPos(1, 64, 0);
        fixture.world.failBlock = casing;
        assertThrows(
            IllegalArgumentException.class,
            () -> BlueprintPlacement.execute(fixture.player, new BlueprintPlan(fixture.player, layout, target, 0)));
        assertTrue(fixture.world.isAirBlock(target.x, target.y, target.z));
        assertNull(fixture.world.getTileEntity(target.x, target.y, target.z));
        assertEquals(1, count(fixture.player, glassItem));
        assertEquals(1, count(fixture.player, casingItem));
        assertFalse(fixture.world.captureBlockSnapshots);
    }

    @Test
    public void laserPlateCapturePreservesPreferenceWithoutCopyingTheRunningBeamOrChangingTheSource() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos position = new BlockPos(20, 70, -15);
        fixture.world.setBlock(position.x, position.y, position.z, laserPlate, 0, 2);
        RenderingTileEntityLaser tile = (RenderingTileEntityLaser) fixture.world
            .getTileEntity(position.x, position.y, position.z);
        tile.realism = true;
        tile.shouldRender = true;
        tile.red = 0.8F;
        tile.rotAxisY = 1;
        tile.rotationAngle = 90;
        BlueprintData saved = BlueprintData.decode(
            BlueprintCapture.region(fixture.player, position, position)
                .encode());
        BlueprintData.Cell plate = saved.cells.get(0);
        assertSame(Item.getItemFromBlock(laserPlate), plate.material.getItem());
        assertEquals(1, plate.material.stackSize);
        assertEquals("laserPlate", plate.settings.getString("adapter"));
        assertTrue(plate.settings.getBoolean("realism"));
        for (String runtime : new String[] { "shouldRender", "rgb_red", "rgb_green", "rgb_blue", "rotAxisX", "rotAxisY",
            "rotAxisZ", "rotationAngle", "id", "x", "y", "z" }) assertFalse(runtime, plate.settings.hasKey(runtime));
        assertTrue(
            BlueprintState.contents(plate.settings)
                .isEmpty());
        assertTrue(tile.shouldRender);
        assertEquals(0.8F, tile.red, 0);
        assertEquals(90, tile.rotationAngle, 0);
        assertSame(tile, fixture.world.getTileEntity(position.x, position.y, position.z));
    }

    @Test
    public void laserPlateSurvivalPlacementRetainsExistingPlateAndReturnsItWhenRemoved() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos source = new BlockPos(20, 64, 0), target = new BlockPos(0, 64, 0);
        fixture.world.setBlock(source.x, source.y, source.z, laserPlate, 0, 2);
        RenderingTileEntityLaser original = (RenderingTileEntityLaser) fixture.world
            .getTileEntity(source.x, source.y, source.z);
        original.realism = true;
        original.shouldRender = true;
        original.red = 0.8F;
        original.rotationAngle = 90;
        BlueprintData data = BlueprintCapture.region(fixture.player, source, source);
        Item plateItem = Item.getItemFromBlock(laserPlate);
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(plateItem, 2));
        BlueprintPlacement.execute(fixture.player, new BlueprintPlan(fixture.player, data, target, 1));
        RenderingTileEntityLaser placed = (RenderingTileEntityLaser) fixture.world
            .getTileEntity(target.x, target.y, target.z);
        assertTrue(placed.realism);
        assertFalse(placed.shouldRender);
        assertEquals(0, placed.red, 0);
        assertEquals(0, placed.rotationAngle, 0);
        assertEquals(1, count(fixture.player, plateItem));
        assertTrue(original.shouldRender);

        placed.shouldRender = true;
        BlueprintPlan retained = new BlueprintPlan(fixture.player, data, target, 1);
        assertEquals(1, retained.kept);
        assertTrue(retained.bill.entries.isEmpty());
        BlueprintPlacement.execute(fixture.player, retained);
        assertSame(placed, fixture.world.getTileEntity(target.x, target.y, target.z));
        assertTrue(placed.shouldRender);
        assertEquals(1, count(fixture.player, plateItem));

        BlueprintData selected = BlueprintCapture.region(fixture.player, target, target);
        BlueprintPlan removal = removal(fixture, selected, target, BlueprintOperation.DELETE);
        assertEquals(1, removal.removed);
        assertEquals(1, removal.returns.entries.size());
        BlueprintPlacement.execute(fixture.player, removal);
        assertSame(Blocks.air, fixture.world.getBlock(target.x, target.y, target.z));
        assertEquals(2, count(fixture.player, plateItem));
    }

    @Test
    public void failedPlacementRestoresExistingLaserPlateRuntimeAndReturnsPayments() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos target = new BlockPos(0, 64, 0);
        fixture.world.setBlock(0, 64, 0, laserPlate, 0, 2);
        RenderingTileEntityLaser original = (RenderingTileEntityLaser) fixture.world.getTileEntity(0, 64, 0);
        original.shouldRender = true;
        original.realism = false;
        original.green = 0.7F;
        original.rotationAngle = 180;
        BlueprintData.Cell plate = BlueprintState.capture(fixture.world, target, target, fixture.player);
        NBTTagCompound preference = (NBTTagCompound) plate.settings.copy();
        preference.setBoolean("realism", true);
        BlueprintData desired = data(
            new BlueprintData.Cell(plate.relative, plate.block, plate.meta, plate.material, preference),
            cell(casing, 1));
        Item casingItem = Item.getItemFromBlock(casing);
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(casingItem));
        fixture.world.fail = new BlockPos(1, 64, 0);
        fixture.world.failBlock = casing;
        assertThrows(
            IllegalArgumentException.class,
            () -> BlueprintPlacement.execute(fixture.player, new BlueprintPlan(fixture.player, desired, target, 0)));
        RenderingTileEntityLaser restored = (RenderingTileEntityLaser) fixture.world.getTileEntity(0, 64, 0);
        assertTrue(restored.shouldRender);
        assertFalse(restored.realism);
        assertEquals(0.7F, restored.green, 0);
        assertEquals(180, restored.rotationAngle, 0);
        assertEquals(1, count(fixture.player, casingItem));
        assertFalse(fixture.world.captureBlockSnapshots);
    }

    @Test
    public void unsupportedTileCaptureReportsItsBlockVariantCoordinatesAndClass() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos position = new BlockPos(-17, 70, 25);
        fixture.world.setBlock(position.x, position.y, position.z, casing, 3, 2);
        TileEntity tile = new TileEntity();
        fixture.world.setTileEntity(position.x, position.y, position.z, tile);
        BlueprintFailure failure = assertThrows(
            BlueprintFailure.class,
            () -> BlueprintCapture.region(fixture.player, position, position));
        NBTTagCompound summary = BlueprintSummary.error(-1, failure);
        NBTTagCompound details = summary.getCompoundTag("failure");
        assertEquals(position.toString(), summary.getString("position"));
        assertEquals("blueprint_test:casing", details.getString("block"));
        assertEquals(3, details.getInteger("meta"));
        assertEquals(TileEntity.class.getName(), details.getString("tile"));
        assertEquals("factoryautomation.blueprint.reason.tile", details.getString("reason"));
        assertEquals(
            3,
            ItemStack.loadItemStackFromNBT(details.getCompoundTag("item"))
                .getItemDamage());
        assertTrue(
            IChatComponent.Serializer.func_150696_a(
                BlueprintSummary.chatMessages(failure)
                    .get(0))
                .contains(position.toString()));
        assertSame(tile, fixture.world.getTileEntity(position.x, position.y, position.z));
    }

    @Test
    public void nestedOversizedInventoryFailureKeepsItsParentBlockAndPositionWithoutTakingItems() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos position = new BlockPos(10, 80, 11);
        fixture.world.setBlock(position.x, position.y, position.z, chest, 0, 2);
        TileEntityChest inventory = new TileEntityChest() {

            @Override
            public int getSizeInventory() {
                return 4096;
            }

            @Override
            public void writeToNBT(NBTTagCompound tag) {
                tag.setString("id", "Chest");
                tag.setInteger("x", xCoord);
                tag.setInteger("y", yCoord);
                tag.setInteger("z", zCoord);
            }
        };
        inventory.setInventorySlotContents(0, ToolBagTestItems.ordinary(7));
        fixture.world.setTileEntity(position.x, position.y, position.z, inventory);
        BlueprintFailure failure = assertThrows(
            BlueprintFailure.class,
            () -> BlueprintState.capture(fixture.world, position, position, fixture.player));
        NBTTagCompound details = failure.details();
        assertEquals(position.toString(), details.getString("position"));
        assertEquals("blueprint_test:chest", details.getString("block"));
        assertEquals("factoryautomation.blueprint.reason.inventory", details.getString("reason"));
        assertEquals(
            "4096",
            details.getTagList("arguments", 8)
                .getStringTagAt(1));
        assertEquals(7, inventory.getStackInSlot(0).stackSize);
    }

    @Test
    public void runningControllerCapturesConfigurationWithoutProcessingStateOrChangingTheSource() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos origin = new BlockPos(20, 80, -30);
        String threadName = Thread.currentThread()
            .getName();
        RunningController machine;
        try {
            // Forge 1.7.10 identifies the logical server by its thread name during GT class initialization.
            Thread.currentThread()
                .setName("Server thread");
            machine = new RunningController();
        } finally {
            Thread.currentThread()
                .setName(threadName);
        }
        machine.mMaxProgresstime = 200;
        machine.mProgresstime = 75;
        machine.mEUt = -128;
        machine.mOutputItems = new ItemStack[] { ToolBagTestItems.ordinary(9) };
        RunningTile tile = allocate(RunningTile.class);
        tile.setMetaTileID((short) 42);
        field(BaseMetaTileEntity.class, "mMetaTileEntity").set(tile, machine);
        machine.setBaseMetaTileEntity(tile);
        fixture.world.setBlock(origin.x, origin.y, origin.z, casing, 0, 2);
        fixture.world.setTileEntity(origin.x, origin.y, origin.z, tile);
        Block previousMachineBlock = GregTechAPI.sBlockMachines;
        try {
            GregTechAPI.sBlockMachines = casing;
            BlueprintData captured = BlueprintCapture.machine(fixture.player, origin);
            BlueprintData saved = BlueprintData.decode(captured.encode());
            assertTrue(saved.machineCapture);
            assertEquals(1, saved.cells.size());
            NBTTagCompound settings = saved.cells.get(0).settings;
            assertEquals(42, settings.getInteger("machine"));
            assertTrue(
                settings.getCompoundTag("config")
                    .getBoolean("batchMode"));
            assertTrue(
                settings.getCompoundTag("config")
                    .getBoolean("mLockedToSingleRecipe"));
            for (String key : new String[] { "mProgresstime", "mMaxProgresstime", "mEUt", "mOutputItemsLength",
                "mOutputItem0", "mOutputFluidsLength", "mStoredEnergy", "mStoredEU" }) {
                assertFalse(key, settings.hasKey(key));
                assertFalse(
                    key,
                    settings.getCompoundTag("config")
                        .hasKey(key));
            }
            assertEquals(200, machine.mMaxProgresstime);
            assertEquals(75, machine.mProgresstime);
            assertEquals(-128, machine.mEUt);
            assertEquals(9, machine.mOutputItems[0].stackSize);
            assertSame(tile, fixture.world.getTileEntity(origin.x, origin.y, origin.z));
        } finally {
            GregTechAPI.sBlockMachines = previousMachineBlock;
        }
    }

    @Test
    public void rightClickedControllerOffersUpdateWithoutOverwritingUntilTheButtonIsPressed() throws Exception {
        Fixture fixture = new Fixture(true);
        BlueprintPlayer player = (BlueprintPlayer) fixture.player;
        BlockPos source = new BlockPos(20, 80, -30);
        RunningTile controller = updateController(fixture, source);
        BlockPos inventoryPosition = new BlockPos(source.x - 1, source.y, source.z);
        fixture.world.setBlock(inventoryPosition.x, inventoryPosition.y, inventoryPosition.z, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world
            .getTileEntity(inventoryPosition.x, inventoryPosition.y, inventoryPosition.z);
        inventory.func_145976_a("Original filters");
        inventory.setInventorySlotContents(4, ToolBagTestItems.ordinary(2));
        Block previous = GregTechAPI.sBlockMachines;
        try (RemovalTool held = new RemovalTool(fixture)) {
            GregTechAPI.sBlockMachines = casing;
            BlueprintData old = data(cell(other, 0));
            BlueprintTool.save(held.stack, old);
            BlueprintTool.toggleFixed(player, held.stack);
            BlockPos projection = BlueprintTool.anchor(player, held.stack);
            assertNotEquals(source, projection);
            assertTrue(
                FactoryAutomation.blueprintTool
                    .onItemUseFirst(held.stack, player, fixture.world, source.x, source.y, source.z, 1, 0, 0, 0));
            ContainerBlueprint screen = (ContainerBlueprint) player.openContainer;
            assertEquals(projection, screen.projectionAnchor());
            assertTrue(screen.summary.getBoolean("canUpdateBlueprint"));
            assertEquals(old.id, BlueprintTool.read(held.stack).id);
            assertTrue(screen.enchantItem(player, 3));
            assertEquals(old.id, BlueprintTool.read(held.stack).id);
            assertSame(player.inventoryContainer, player.openContainer);
            FactoryAutomation.blueprintTool
                .onItemUseFirst(held.stack, player, fixture.world, source.x, source.y, source.z, 1, 0, 0, 0);
            screen = (ContainerBlueprint) player.openContainer;
            inventory.func_145976_a("Updated filters");
            inventory.setInventorySlotContents(4, ToolBagTestItems.ordinary(7));
            controller.disableBatch = true;
            assertTrue(screen.enchantItem(player, ContainerBlueprint.UPDATE_BLUEPRINT));
            BlueprintData updated = BlueprintData.decode(
                BlueprintTool.read(held.stack)
                    .encode());
            assertNotEquals(old.id, updated.id);
            assertTrue(updated.machineCapture);
            assertEquals(2, updated.cells.size());
            assertEquals(42, updated.controller.settings.getInteger("machine"));
            assertFalse(
                updated.controller.settings.getCompoundTag("config")
                    .getBoolean("batchMode"));
            BlueprintData.Cell contents = updated.cellAt(new BlockPos(-1, 0, 0));
            assertEquals(
                "Updated filters",
                contents.settings.getCompoundTag("config")
                    .getString("CustomName"));
            assertEquals(
                7,
                BlueprintState.contents(contents.settings)
                    .get(0).stackSize);
            assertSame(controller, fixture.world.getTileEntity(source.x, source.y, source.z));
            assertSame(
                inventory,
                fixture.world.getTileEntity(inventoryPosition.x, inventoryPosition.y, inventoryPosition.z));
            assertEquals(7, inventory.getStackInSlot(4).stackSize);
            assertSame(player.inventoryContainer, player.openContainer);
            assertFalse(BlueprintTool.fixed(player, held.stack));
            assertEquals(BlueprintOperation.COPY, BlueprintTool.operation(held.stack));
            assertEquals(1, player.messages.size());
            assertEquals(source, BlueprintTool.anchor(player, held.stack));
            player.posX += 12;
            player.rotationYaw += 180;
            assertEquals(new BlockPos(source.x + 12, source.y, source.z), BlueprintTool.anchor(player, held.stack));
        } finally {
            GregTechAPI.sBlockMachines = previous;
        }
    }

    @Test
    public void failedBlueprintUpdateKeepsTheOldBlueprintAndReportsTheRejectedPosition() throws Exception {
        Fixture fixture = new Fixture(true);
        BlueprintPlayer player = (BlueprintPlayer) fixture.player;
        BlockPos source = new BlockPos(20, 80, -30);
        updateController(fixture, source);
        fixture.world.setBlock(source.x - 1, source.y, source.z, chest, 0, 2);
        Block previous = GregTechAPI.sBlockMachines;
        try (RemovalTool held = new RemovalTool(fixture)) {
            GregTechAPI.sBlockMachines = casing;
            BlueprintTool.save(held.stack, data(cell(other, 0)));
            ContainerBlueprint screen = new ContainerBlueprint(false, player, new BlockPos(0, 64, 0));
            player.openContainer = screen;
            screen.offerBlueprintUpdate(source);
            NBTTagCompound before = (NBTTagCompound) held.stack.getTagCompound()
                .copy();
            fixture.world.denied = new BlockPos(source.x - 1, source.y, source.z);
            assertTrue(screen.enchantItem(player, ContainerBlueprint.UPDATE_BLUEPRINT));
            assertEquals(before, held.stack.getTagCompound());
            assertSame(screen, player.openContainer);
            assertEquals("factoryautomation.blueprint.permission", screen.summary.getString("status"));
            assertEquals(fixture.world.denied.toString(), screen.summary.getString("position"));
            assertFalse(player.messages.isEmpty());
            assertSame(chest, fixture.world.getBlock(source.x - 1, source.y, source.z));
        } finally {
            GregTechAPI.sBlockMachines = previous;
        }
    }

    @Test
    public void blueprintUpdateRequiresTheClickedControllerAndAnUnchangedOpenToolSession() throws Exception {
        Fixture fixture = new Fixture(true);
        BlockPos source = new BlockPos(20, 80, -30);
        updateController(fixture, source);
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintData saved = data(cell(other, 0));
            BlueprintTool.save(held.stack, saved);
            for (BlueprintOperation operation : BlueprintOperation.values()) {
                ContainerBlueprint screen = operation == BlueprintOperation.COPY
                    ? new ContainerBlueprint(false, fixture.player, new BlockPos(0, 64, 0))
                    : new ContainerBlueprint(fixture.player, saved, source, operation);
                fixture.player.openContainer = screen;
                assertFalse(screen.enchantItem(fixture.player, ContainerBlueprint.UPDATE_BLUEPRINT));
                screen.offerBlueprintUpdate(new BlockPos(0, 64, 0));
                assertFalse(screen.enchantItem(fixture.player, ContainerBlueprint.UPDATE_BLUEPRINT));
                if (operation != BlueprintOperation.COPY) {
                    screen.offerBlueprintUpdate(source);
                    assertFalse(screen.enchantItem(fixture.player, ContainerBlueprint.UPDATE_BLUEPRINT));
                }
            }
            ContainerBlueprint screen = new ContainerBlueprint(false, fixture.player, new BlockPos(0, 64, 0));
            fixture.player.openContainer = screen;
            screen.offerBlueprintUpdate(source);
            fixture.player.openContainer = fixture.player.inventoryContainer;
            assertFalse(screen.enchantItem(fixture.player, ContainerBlueprint.UPDATE_BLUEPRINT));
            fixture.player.openContainer = screen;
            fixture.player.inventory.currentItem = 1;
            fixture.player.inventory.setInventorySlotContents(1, held.stack.copy());
            assertFalse(screen.enchantItem(fixture.player, ContainerBlueprint.UPDATE_BLUEPRINT));
            fixture.player.inventory.currentItem = 0;
            NBTTagCompound original = (NBTTagCompound) held.stack.getTagCompound()
                .copy();
            BlueprintTool.adjust(held.stack, 0);
            assertFalse(screen.enchantItem(fixture.player, ContainerBlueprint.UPDATE_BLUEPRINT));
            held.stack.setTagCompound(original);
            updateController(fixture, source);
            assertFalse(screen.enchantItem(fixture.player, ContainerBlueprint.UPDATE_BLUEPRINT));
            assertEquals(saved.id, BlueprintTool.read(held.stack).id);
        }
    }

    @Test
    public void rotationFollowKeepsSeparatePersistedDefaultsAndManualRotationForEachCaptureMode() throws Exception {
        Fixture fixture = new Fixture(true);
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintData data = data(cell(casing, 0), cell(casing, 3));
            BlueprintTool.save(held.stack, data);
            ContainerBlueprint settings = new ContainerBlueprint(true, fixture.player, new BlockPos(0, 0, 0));
            fixture.player.openContainer = settings;
            fixture.player.rotationYaw = 90;
            assertFalse(BlueprintTool.followsRotation(held.stack));
            assertTrue(settings.enchantItem(fixture.player, ContainerBlueprint.FOLLOW_ROTATION));
            assertTrue(BlueprintTool.followsRotation(held.stack));
            int initial = BlueprintTool.projectionRotation(fixture.player, held.stack, data);
            BlockPos original = BlueprintTool.anchor(fixture.player, held.stack);
            assertTrue(settings.enchantItem(fixture.player, ContainerBlueprint.FOLLOW_ROTATION));
            assertFalse(settings.summary.getBoolean("followRotation"));
            assertEquals(initial, BlueprintTool.projectionRotation(fixture.player, held.stack, data));
            fixture.player.rotationYaw = 270;
            assertEquals(original, BlueprintTool.anchor(fixture.player, held.stack));
            fixture.player.posX += 15;
            assertEquals(initial, BlueprintTool.projectionRotation(fixture.player, held.stack, data));
            assertEquals(
                new BlockPos(original.x + 15, original.y, original.z),
                BlueprintTool.anchor(fixture.player, held.stack));
            BlueprintTool.adjust(held.stack, 7);
            assertEquals(
                Math.floorMod(initial + 1, 4),
                BlueprintTool.projectionRotation(fixture.player, held.stack, data));
            // Restore the session's manual offset before testing a different settings button.
            BlueprintTool.adjust(held.stack, 6);
            assertTrue(settings.enchantItem(fixture.player, 0));
            assertTrue(BlueprintTool.regionMode(held.stack));
            assertFalse(BlueprintTool.followsRotation(held.stack));
            assertEquals(0, BlueprintTool.projectionRotation(fixture.player, held.stack, data));
            assertTrue(settings.enchantItem(fixture.player, ContainerBlueprint.FOLLOW_ROTATION));
            assertTrue(BlueprintTool.followsRotation(held.stack));
            assertTrue(settings.enchantItem(fixture.player, 0));
            assertFalse(BlueprintTool.followsRotation(held.stack));
            assertEquals(initial, BlueprintTool.projectionRotation(fixture.player, held.stack, data));
            ItemStack restored = held.stack.copy();
            BlueprintTool.clear(restored);
            BlueprintTool.save(restored, data);
            assertFalse(BlueprintTool.followsRotation(restored));
            NBTTagCompound tag = BlueprintTool.tag(restored);
            tag.setBoolean("region", true);
            BlueprintTool.write(restored, tag);
            assertTrue(BlueprintTool.followsRotation(restored));
        }
    }

    @Test
    public void regionDefaultKeepsCapturedOrientationAndStillAllowsManualRotationAndMovement() throws Exception {
        Fixture fixture = new Fixture(true);
        try (RemovalTool held = new RemovalTool(fixture)) {
            NBTTagCompound tag = BlueprintTool.tag(held.stack);
            tag.setBoolean("region", true);
            BlueprintTool.write(held.stack, tag);
            BlueprintData saved = data(cell(casing, 0), cell(casing, 2));
            BlockPos source = new BlockPos(-30, 67, 12);
            BlueprintTool.save(held.stack, saved, fixture.player, source);
            assertFalse(BlueprintTool.followsRotation(held.stack));
            BlockPos original = BlueprintTool.anchor(fixture.player, held.stack);
            assertEquals(source, original);
            for (int yaw : new int[] { 0, 90, 180, 270 }) {
                fixture.player.rotationYaw = yaw;
                assertEquals(0, BlueprintTool.projectionRotation(fixture.player, held.stack, saved));
                assertEquals(original, BlueprintTool.anchor(fixture.player, held.stack));
            }
            fixture.player.posX += 10;
            assertNotEquals(original, BlueprintTool.anchor(fixture.player, held.stack));
            BlueprintTool.adjust(held.stack, 7);
            assertEquals(1, BlueprintTool.projectionRotation(fixture.player, held.stack, saved));
            BlueprintTool.toggleFixed(fixture.player, held.stack);
            BlockPos pinned = BlueprintTool.anchor(fixture.player, held.stack);
            fixture.player.posX += 20;
            fixture.player.rotationYaw = 180;
            assertEquals(pinned, BlueprintTool.anchor(fixture.player, held.stack));
            assertEquals(1, BlueprintTool.projectionRotation(fixture.player, held.stack, saved));
        }
    }

    @Test
    public void disabledSnappingPreservesEveryCapturedBlockRelativeToPlayerAcrossMovementAndReload() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = true;
        fixture.player.posX = -10.3;
        fixture.player.posZ = 20.8;
        ItemStack tool = ToolBagTestItems.ordinary(1);
        NBTTagCompound tag = BlueprintTool.tag(tool);
        tag.setBoolean("machineFollowRotation", false);
        BlueprintTool.write(tool, tag);
        BlueprintData saved = data(
            cell(casing, new BlockPos(-128, -24, -255)),
            cell(other, new BlockPos(127, 170, 255)));
        BlockPos source = new BlockPos(-20, 70, 25);
        BlueprintTool.save(tool, saved, fixture.player, source);
        assertEquals(source, BlueprintTool.anchor(fixture.player, tool));
        for (int yaw : new int[] { 0, 90, 180, 270 }) {
            fixture.player.rotationYaw = yaw;
            fixture.player.rotationPitch = yaw - 90;
            fixture.world.ground = new MovingObjectPosition(yaw, yaw, yaw, 1, Vec3.createVectorHelper(yaw, yaw, yaw));
            assertEquals(source, BlueprintTool.anchor(fixture.player, tool));
            assertEquals(0, BlueprintTool.projectionRotation(fixture.player, tool, saved));
        }
        assertNull(fixture.world.traceStart);
        fixture.player.posX -= 17;
        fixture.player.posZ += 8;
        field(Entity.class, "boundingBox")
            .set(fixture.player, fixture.player.boundingBox.getOffsetBoundingBox(0, 5, 0));
        BlockPos moved = new BlockPos(source.x - 17, source.y + 5, source.z + 8);
        assertEquals(moved, BlueprintTool.anchor(fixture.player, tool));
        ItemStack reloaded = tool.copy();
        BlueprintData restored = BlueprintTool.read(reloaded);
        assertEquals(moved, BlueprintTool.anchor(fixture.player, reloaded));
        BlueprintPlan plan = new BlueprintPlan(fixture.player, restored, moved, 0);
        BlueprintPlacement.execute(fixture.player, plan);
        for (BlueprintData.Cell cell : restored.cells) {
            BlockPos original = saved.place(cell.relative, source, 0);
            BlockPos target = restored.place(cell.relative, moved, 0);
            assertEquals(new BlockPos(original.x - 17, original.y + 5, original.z + 8), target);
            assertEquals(
                cell.block,
                Block.blockRegistry.getNameForObject(fixture.world.getBlock(target.x, target.y, target.z)));
        }
        ClientEyePlayer client = allocate(ClientEyePlayer.class);
        client.worldObj = fixture.world;
        field(Entity.class, "boundingBox").set(client, fixture.player.boundingBox);
        client.posX = fixture.player.posX;
        client.posZ = fixture.player.posZ;
        client.posY = fixture.player.posY + 1.62F;
        client.rotationYaw = 135;
        assertEquals(moved, BlueprintTool.anchor(client, reloaded));
    }

    @Test
    public void relativeProjectionRetainsKeyboardAxesAndResumesFromItsPinnedPosition() throws Exception {
        Fixture fixture = new Fixture();
        ItemStack tool = ToolBagTestItems.ordinary(1);
        NBTTagCompound tag = BlueprintTool.tag(tool);
        tag.setBoolean("region", true);
        BlueprintTool.write(tool, tag);
        BlueprintData saved = data(cell(casing, 0), cell(casing, 4));
        BlockPos source = new BlockPos(3, 68, -7);
        BlueprintTool.save(tool, saved, fixture.player, source);
        fixture.player.rotationYaw = 180;
        BlueprintTool.adjust(tool, 0);
        BlueprintTool.adjust(tool, 2);
        BlueprintTool.adjust(tool, 4);
        BlockPos adjusted = new BlockPos(source.x + 1, source.y + 1, source.z + 1);
        assertEquals(adjusted, BlueprintTool.anchor(fixture.player, tool));
        BlueprintTool.adjust(tool, 7);
        assertEquals(adjusted, BlueprintTool.anchor(fixture.player, tool));
        assertEquals(1, BlueprintTool.projectionRotation(fixture.player, tool, saved));
        assertTrue(BlueprintTool.toggleFixed(fixture.player, tool));
        fixture.player.posX += 40;
        fixture.player.rotationYaw = 90;
        assertEquals(adjusted, BlueprintTool.anchor(fixture.player, tool));
        assertFalse(BlueprintTool.toggleFixed(fixture.player, tool));
        assertEquals(adjusted, BlueprintTool.anchor(fixture.player, tool));
        assertEquals(1, BlueprintTool.projectionRotation(fixture.player, tool, saved));
        fixture.player.posZ -= 6;
        assertEquals(new BlockPos(adjusted.x, adjusted.y, adjusted.z - 6), BlueprintTool.anchor(fixture.player, tool));
    }

    @Test
    public void legacyRegionInitializesOnceBeforeGuiAndRecaptureReplacesItsTranslationBaseline() throws Exception {
        Fixture fixture = new Fixture(true);
        try (RemovalTool held = new RemovalTool(fixture)) {
            NBTTagCompound tag = BlueprintTool.tag(held.stack);
            tag.setBoolean("region", true);
            BlueprintTool.write(held.stack, tag);
            BlueprintData saved = data(cell(casing, 0));
            BlueprintTool.save(held.stack, saved);
            FactoryAutomation.blueprintTool.onUpdate(held.stack, fixture.world, fixture.player, 0, true);
            BlockPos initial = BlueprintTool.anchor(fixture.player, held.stack);
            fixture.player.posZ += 9;
            fixture.player.rotationYaw = 180;
            FactoryAutomation.blueprintTool.onUpdate(held.stack, fixture.world, fixture.player, 0, true);
            assertEquals(
                new BlockPos(initial.x, initial.y, initial.z + 9),
                BlueprintTool.anchor(fixture.player, held.stack));
            ContainerBlueprint settings = new ContainerBlueprint(true, fixture.player, new BlockPos(0, 0, 0));
            fixture.player.openContainer = settings;
            assertTrue(settings.canInteractWith(fixture.player));
            assertTrue(settings.enchantItem(fixture.player, 1));
            BlueprintTool.adjust(held.stack, 7);
            BlueprintTool.adjust(held.stack, 2);
            BlockPos next = new BlockPos(-16, 90, 31);
            BlueprintTool.save(held.stack, saved, fixture.player, next);
            assertEquals(next, BlueprintTool.anchor(fixture.player, held.stack));
            assertEquals(0, BlueprintTool.projectionRotation(fixture.player, held.stack, saved));
            assertFalse(BlueprintTool.initializeTranslation(fixture.player, held.stack));
            tag = BlueprintTool.tag(held.stack);
            tag.removeTag("regionRelativeProjection");
            tag.setByteArray("data", new byte[] { 1, 2, 3 });
            BlueprintTool.write(held.stack, tag);
            fixture.player.closeScreen();
            FactoryAutomation.blueprintTool.onUpdate(held.stack, fixture.world, fixture.player, 0, true);
            assertThrows(IllegalArgumentException.class, () -> BlueprintTool.read(held.stack));
        }
    }

    @Test
    public void importedPreviewUsesOneInitialPositionAndThenOnlyPlayerTranslation() throws Exception {
        Fixture fixture = new Fixture();
        ItemStack tool = ToolBagTestItems.ordinary(1);
        NBTTagCompound tag = BlueprintTool.tag(tool);
        tag.setBoolean("region", true);
        BlueprintTool.write(tool, tag);
        BlueprintData saved = data(cell(casing, new BlockPos(-30, -24, 50)), cell(other, new BlockPos(30, 24, 60)));
        BlueprintTool.save(tool, saved, fixture.player, null);
        BlockPos first = BlueprintTool.anchor(fixture.player, tool);
        assertEquals(64, first.y + saved.rotatedMinimum(0).y);
        fixture.player.rotationYaw = 180;
        fixture.player.posX += 10;
        assertEquals(new BlockPos(first.x + 10, first.y, first.z), BlueprintTool.anchor(fixture.player, tool));
        assertEquals(0, BlueprintTool.projectionRotation(fixture.player, tool, saved));
    }

    @Test
    public void emptyRegionCanStartInAirAndFinishWithOrdinaryAirUseIncludingContents() throws Exception {
        Fixture fixture = new Fixture(true);
        BlueprintPlayer player = (BlueprintPlayer) fixture.player;
        try (RemovalTool held = new RemovalTool(fixture)) {
            NBTTagCompound tag = BlueprintTool.tag(held.stack);
            tag.setBoolean("region", true);
            BlueprintTool.write(held.stack, tag);
            player.posX = player.posZ = 0.5;
            FactoryAutomation.blueprintTool.onItemRightClick(held.stack, fixture.world, player);
            assertTrue(((ContainerBlueprint) player.openContainer).settings);
            assertNull(BlueprintTool.start(held.stack, 0));
            player.closeScreen();
            BlockPos first = BlueprintTool.regionPoint(player);
            assertTrue(BlueprintTool.beginAirSelection(player, held.stack));
            assertEquals(new BlockPos(0, 65, 4), first);
            assertEquals(first, BlueprintTool.start(held.stack, 0));
            fixture.world.setBlock(first.x + 1, first.y, first.z, chest, 0, 2);
            TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(first.x + 1, first.y, first.z);
            inventory.setInventorySlotContents(2, ToolBagTestItems.ordinary(5));
            player.posX += 2;
            BlockPos second = BlueprintTool.regionPoint(player);
            assertEquals(new BlockPos(2, 65, 4), second);
            FactoryAutomation.blueprintTool.onItemRightClick(held.stack, fixture.world, player);
            BlueprintData captured = BlueprintData.decode(
                BlueprintTool.read(held.stack)
                    .encode());
            assertEquals(3, captured.cells.size());
            assertFalse(captured.machineCapture);
            assertTrue(
                captured.cells.get(0)
                    .air());
            assertTrue(
                captured.cellAt(new BlockPos(2, 0, 0))
                    .air());
            assertEquals(
                5,
                BlueprintState.contents(captured.cellAt(new BlockPos(1, 0, 0)).settings)
                    .get(0).stackSize);
            assertSame(inventory, fixture.world.getTileEntity(first.x + 1, first.y, first.z));
            assertEquals(5, inventory.getStackInSlot(2).stackSize);
            assertNull(BlueprintTool.start(held.stack, 0));
            assertSame(player.inventoryContainer, player.openContainer);
            assertEquals(first, BlueprintTool.anchor(player, held.stack));
            player.rotationYaw = 180;
            assertEquals(first, BlueprintTool.anchor(player, held.stack));
        }
    }

    @Test
    public void airSelectionRequestCannotOverrideSavedBlueprintOrExistingStartAndChecksHeldSlot() throws Exception {
        Fixture fixture = new Fixture(true);
        CapturingHandler handler = allocate(CapturingHandler.class);
        handler.packets = new ArrayList<>();
        handler.playerEntity = fixture.player;
        field(NetHandlerPlayServer.class, "netManager").set(handler, allocate(OpenBlueprintConnection.class));
        Map<?, ?> pending = (Map<?, ?>) field(BlueprintNetwork.class, "PENDING").get(null);
        MessageContext context = allocate(MessageContext.class);
        field(MessageContext.class, "netHandler").set(context, handler);
        BlueprintNetwork.RequestHandler receiver = new BlueprintNetwork.RequestHandler();
        try (RemovalTool held = new RemovalTool(fixture)) {
            NBTTagCompound tag = BlueprintTool.tag(held.stack);
            tag.setBoolean("region", true);
            BlueprintTool.write(held.stack, tag);
            BlueprintNetwork input = new BlueprintNetwork();
            TickEvent.ServerTickEvent tick = new TickEvent.ServerTickEvent(TickEvent.Phase.END);
            BlueprintNetwork.Request request = new BlueprintNetwork.Request();
            request.action = 13;
            request.slot = 1;
            receiver.onMessage(request, context);
            input.tick(tick);
            assertNull(BlueprintTool.start(held.stack, 0));
            request.slot = 0;
            receiver.onMessage(request, context);
            input.tick(tick);
            BlockPos first = BlueprintTool.start(held.stack, 0);
            assertNotNull(first);
            fixture.player.posX += 20;
            receiver.onMessage(request, context);
            input.tick(tick);
            assertEquals(first, BlueprintTool.start(held.stack, 0));
            BlueprintData saved = data(cell(casing, 0));
            BlueprintTool.save(held.stack, saved);
            receiver.onMessage(request, context);
            input.tick(tick);
            assertNull(BlueprintTool.start(held.stack, 0));
            assertEquals(saved.id, BlueprintTool.read(held.stack).id);
            request.action = 12;
            receiver.onMessage(request, context);
            input.tick(tick);
            assertTrue(BlueprintTool.fixed(fixture.player, held.stack));
            assertNull(BlueprintTool.start(held.stack, 0));
        } finally {
            pending.remove(handler);
        }
    }

    @Test
    public void airSelectionUsesTheSameEyePointOnClientAndServerIncludingNegativeCoordinatesAndPitch()
        throws Exception {
        Fixture fixture = new Fixture(true);
        fixture.player.posX = -10.5;
        fixture.player.posZ = -0.5;
        fixture.player.rotationYaw = 90;
        fixture.player.rotationPitch = -45;
        BlockPos server = BlueprintTool.regionPoint(fixture.player);
        ClientEyePlayer client = allocate(ClientEyePlayer.class);
        client.worldObj = fixture.world;
        client.posX = fixture.player.posX;
        client.posZ = fixture.player.posZ;
        client.rotationYaw = fixture.player.rotationYaw;
        client.rotationPitch = fixture.player.rotationPitch;
        client.eyeHeight = client.getDefaultEyeHeight();
        field(Entity.class, "boundingBox").set(client, fixture.player.boundingBox);
        assertEquals(server, BlueprintTool.regionPoint(client));
        assertEquals(new BlockPos(-14, 68, -1), server);
        fixture.world.ground = new MovingObjectPosition(-12, 67, -1, 1, Vec3.createVectorHelper(-12, 67, -1));
        assertEquals(new BlockPos(-12, 67, -1), BlueprintTool.regionPoint(client));
        assertEquals(BlueprintTool.regionPoint(client), BlueprintTool.regionPoint(fixture.player));
    }

    private static RunningTile updateController(Fixture fixture, BlockPos source) throws Exception {
        String threadName = Thread.currentThread()
            .getName();
        RunningController machine;
        try {
            Thread.currentThread()
                .setName("Server thread");
            machine = new RunningController(true);
        } finally {
            Thread.currentThread()
                .setName(threadName);
        }
        RunningTile tile = allocate(RunningTile.class);
        tile.setMetaTileID((short) 42);
        field(BaseMetaTileEntity.class, "mMetaTileEntity").set(tile, machine);
        machine.setBaseMetaTileEntity(tile);
        fixture.world.setBlock(source.x, source.y, source.z, casing, 0, 2);
        fixture.world.setTileEntity(source.x, source.y, source.z, tile);
        return tile;
    }

    @Test
    public void missingMaterialsPlaceAvailableBlocksAndTopUpWithoutPayingTwice() throws Exception {
        Fixture fixture = new Fixture();
        BlueprintData data = data(cell(casing, 0), cell(casing, 1));
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 1));
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0);
        plan.query(fixture.player);
        assertFalse(plan.bill.sufficient());
        assertTrue(
            BlueprintSummary.create(plan, 1, "")
                .getBoolean("ready"));
        BlueprintPlacement.Result first = BlueprintPlacement.execute(fixture.player, plan);
        assertFalse(first.complete);
        assertEquals(1, first.placed);
        assertSame(casing, fixture.world.getBlock(0, 64, 0));
        assertSame(Blocks.air, fixture.world.getBlock(1, 64, 0));
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));

        BlueprintPlan remaining = new BlueprintPlan(fixture.player, data, plan.origin, 0);
        assertEquals(1, remaining.bill.entries.get(0).required);
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 1));
        assertTrue(BlueprintPlacement.execute(fixture.player, remaining).complete);
        assertSame(casing, fixture.world.getBlock(1, 64, 0));
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));
        assertTrue(
            BlueprintPlacement
                .execute(fixture.player, new BlueprintPlan(fixture.player, data, plan.origin, 0)).complete);
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));
    }

    @Test
    public void changedConfirmationNeverModifiesTheWorldOrConsumesMaterials() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 1));
        BlueprintPlan plan = new BlueprintPlan(
            fixture.player,
            data(cell(casing, 0), cell(casing, 1)),
            new BlockPos(0, 64, 0),
            0);
        fixture.world.setBlock(1, 64, 0, other, 0, 2);
        assertThrows(IllegalArgumentException.class, () -> BlueprintPlacement.execute(fixture.player, plan));
        assertSame(other, fixture.world.getBlock(1, 64, 0));
        assertEquals(1, fixture.player.inventory.getStackInSlot(0).stackSize);
    }

    @Test
    public void failedPartialBuildKeepsItsDiagnosticAcrossRefreshesAndCanBeRetried() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos origin = new BlockPos(0, 64, 0);
        CapturingHandler handler = allocate(CapturingHandler.class);
        handler.packets = new ArrayList<>();
        fixture.player.playerNetServerHandler = handler;
        Field channel = field(dev.gtnh.factoryautomation.network.BlueprintNetwork.class, "channel");
        Object previousChannel = channel.get(null);
        channel.set(null, allocate(SilentBlueprintChannel.class));
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintTool.save(held.stack, data(cell(casing, 0), cell(other, 1)));
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(Item.getItemFromBlock(casing)));
            ContainerBlueprint confirmation = new ContainerBlueprint(false, fixture.player, origin);
            confirmation.lockProjectionRotation(0);
            fixture.player.openContainer = confirmation;
            fixture.world.fail = origin;
            fixture.world.failBlock = casing;
            assertTrue(confirmation.enchantItem(fixture.player, 2));
            NBTTagCompound failure = confirmation.summary.getCompoundTag("failure");
            assertEquals("factoryautomation.blueprint.stage.blocks", failure.getString("stage"));
            assertEquals(origin.toString(), failure.getString("position"));
            assertNotNull(ItemStack.loadItemStackFromNBT(failure.getCompoundTag("item")));
            assertFalse(handler.packets.isEmpty());
            for (int tick = 0; tick < 100; tick++) confirmation.detectAndSendChanges();
            assertEquals(failure, confirmation.summary.getCompoundTag("failure"));
            assertEquals("factoryautomation.blueprint.placement", confirmation.summary.getString("status"));
            assertTrue(confirmation.summary.getBoolean("ready"));
            assertSame(Blocks.air, fixture.world.getBlock(origin.x, origin.y, origin.z));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(casing)));
            fixture.world.fail = null;
            assertTrue(confirmation.enchantItem(fixture.player, 2));
            assertEquals("", confirmation.summary.getString("status"));
            assertFalse(confirmation.summary.hasKey("failure"));
            assertSame(casing, fixture.world.getBlock(origin.x, origin.y, origin.z));
            assertSame(Blocks.air, fixture.world.getBlock(origin.x + 1, origin.y, origin.z));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));
        } finally {
            channel.set(null, previousChannel);
        }
    }

    @Test
    public void noAvailableBlockLeavesReplacementAndItsInventoryUntouched() throws Exception {
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        ItemStack lens = ToolBagTestItems.ordinary(8);
        inventory.setInventorySlotContents(2, lens);
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(other), 1));
        BlueprintPlan plan = new BlueprintPlan(
            fixture.player,
            data(cell(casing, 0), cell(other, 1)),
            new BlockPos(0, 64, 0),
            0);
        plan.query(fixture.player);
        NBTTagCompound summary = BlueprintSummary.create(plan, 1, "");
        assertEquals(0, summary.getInteger("replaced"));
        assertEquals(1, summary.getInteger("added"));
        assertEquals(
            2,
            summary.getTagList("rows", 10)
                .tagCount());
        BlueprintPlacement.Result result = BlueprintPlacement.execute(fixture.player, plan);
        assertFalse(result.complete);
        assertSame(chest, fixture.world.getBlock(0, 64, 0));
        assertSame(inventory, fixture.world.getTileEntity(0, 64, 0));
        assertEquals(8, inventory.getStackInSlot(2).stackSize);
        assertSame(other, fixture.world.getBlock(1, 64, 0));
        assertEquals(0, count(fixture.player, lens.getItem()));
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(chest)));
    }

    @Test
    public void missingEverythingLeavesNewPositionsEmptyAndDisablesConfirmation() throws Exception {
        Fixture fixture = new Fixture();
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data(cell(casing, 0)), new BlockPos(0, 64, 0), 0);
        plan.query(fixture.player);
        assertFalse(
            BlueprintSummary.create(plan, 1, "")
                .getBoolean("ready"));
        assertEquals(0, BlueprintPlacement.execute(fixture.player, plan).placed);
        assertTrue(fixture.world.blocks.isEmpty());
    }

    @Test
    public void partialMachineCaptureDoesNotRequireTheUnfinishedStructureToForm() throws Exception {
        Fixture fixture = new Fixture();
        BlueprintData data = new BlueprintData("machine", Arrays.asList(cell(casing, 0), cell(casing, 1)), true);
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 1));
        BlueprintPlacement.Result result = BlueprintPlacement
            .execute(fixture.player, new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0));
        assertFalse(result.complete);
        assertSame(casing, fixture.world.getBlock(0, 64, 0));
        assertSame(Blocks.air, fixture.world.getBlock(1, 64, 0));
    }

    @Test
    public void blueprintWithInternalAirCanOpenConfirmationAndPlaceIntoEmptySpace() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = true;
        Object ids = field(net.minecraft.util.RegistryNamespaced.class, "underlyingIntegerMap").get(Item.itemRegistry);
        java.util.List<Object> items = (java.util.List<Object>) field(
            net.minecraft.util.ObjectIntIdentityMap.class,
            "field_148748_b").get(ids);
        int airId = Block.getIdFromBlock(Blocks.air);
        Object previousAirItem = items.get(airId);
        try {
            // The real air block has no ItemBlock. Older fixtures registered a dummy item for air, hiding this bug.
            items.set(airId, null);
            assertNull(Item.getItemFromBlock(Blocks.air));
            BlueprintData blueprint = data(
                cell(casing, 0),
                new BlueprintData.Cell(new BlockPos(1, 0, 0), "minecraft:air", 0, null, new NBTTagCompound()));
            BlueprintPlan plan = new BlueprintPlan(fixture.player, blueprint, new BlockPos(0, 64, 0), 0);
            plan.query(fixture.player);
            assertTrue(
                BlueprintSummary.create(plan, 1, "")
                    .getBoolean("ready"));
            BlueprintPlacement.execute(fixture.player, plan);
            assertSame(casing, fixture.world.getBlock(0, 64, 0));
            assertSame(Blocks.air, fixture.world.getBlock(1, 64, 0));
        } finally {
            items.set(airId, previousAirItem);
        }
    }

    @Test
    public void savedRegionAndNeiAirPreserveNeighboringBuildingsAcrossRotations() throws Exception {
        for (boolean nei : new boolean[] { false, true })
            for (boolean creative : new boolean[] { false, true }) for (int rotation = 0; rotation < 4; rotation++) {
                Fixture fixture = new Fixture();
                BlockPos source = new BlockPos(20, 64, 0), origin = new BlockPos(-12, 70, 8);
                fixture.world.setBlock(source.x, source.y, source.z, casing, 0, 2);
                fixture.world.setBlock(source.x + 2, source.y, source.z, other, 0, 2);
                BlueprintData captured = nei
                    ? BlueprintPreview.capture(
                        fixture.world,
                        Arrays.asList(
                            CoordinatePacker.pack(source.x, source.y, source.z),
                            CoordinatePacker.pack(source.x + 2, source.y, source.z)),
                        "NEI machine")
                    : BlueprintCapture.region(fixture.player, source, new BlockPos(source.x + 2, source.y, source.z));
                // Existing serialized blueprints keep their air and rotation bounds, but must not clear them.
                BlueprintData blueprint = BlueprintData.decode(captured.encode());
                BlockPos empty = blueprint.cells.stream()
                    .filter(BlueprintData.Cell::air)
                    .findFirst()
                    .get().relative;
                java.util.List<BlueprintData.Cell> solids = blueprint.cells.stream()
                    .filter(cell -> !cell.air())
                    .collect(java.util.stream.Collectors.toList());
                BlockPos replacing = blueprint.place(solids.get(0).relative, origin, rotation);
                BlockPos adding = blueprint.place(solids.get(1).relative, origin, rotation);
                BlockPos neighbor = blueprint.place(empty, origin, rotation);
                fixture.world.setBlock(replacing.x, replacing.y, replacing.z, other, 0, 2);
                fixture.world.setBlock(neighbor.x, neighbor.y, neighbor.z, chest, 3, 2);
                TileEntityChest inventory = (TileEntityChest) fixture.world
                    .getTileEntity(neighbor.x, neighbor.y, neighbor.z);
                inventory.setInventorySlotContents(2, ToolBagTestItems.ordinary(5));
                NBTTagCompound named = BlueprintState.full(inventory);
                named.setString("CustomName", "旁边的化学反应机");
                inventory.readFromNBT(named);
                fixture.player.capabilities.isCreativeMode = creative;
                if (!creative) {
                    fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing)));
                    fixture.player.inventory.setInventorySlotContents(1, new ItemStack(Item.getItemFromBlock(other)));
                }
                BlueprintPlan plan = new BlueprintPlan(fixture.player, blueprint, origin, rotation);
                plan.query(fixture.player);
                assertEquals(2, plan.selection.groups.size());
                assertFalse(plan.selection.includes(empty));
                assertEquals(2, plan.changes.size());
                assertEquals(0, plan.removed);
                assertEquals(1, plan.replaced);
                assertEquals(1, plan.added);
                assertEquals(1, plan.returns.entries.size());
                NBTTagCompound summary = BlueprintSummary.create(plan, 1, "");
                assertTrue(summary.getBoolean("ready"));
                assertEquals(0, summary.getInteger("removed"));
                net.minecraft.nbt.NBTTagList rows = summary.getTagList("rows", 10);
                for (int i = 0; i < rows.tagCount(); i++) {
                    ItemStack item = BlueprintState.readItem(
                        rows.getCompoundTagAt(i)
                            .getCompoundTag("item"));
                    assertTrue(item == null || item.getItem() != Item.getItemFromBlock(chest));
                }
                // The unrelated building can keep changing after confirmation without invalidating this build.
                inventory.setInventorySlotContents(2, ToolBagTestItems.ordinary(7));
                NBTTagCompound before = BlueprintState.full(inventory);
                BlueprintPlacement.Result result = BlueprintPlacement.execute(fixture.player, plan);
                assertTrue(result.complete);
                assertEquals(2, result.placed);
                assertSame(casing, fixture.world.getBlock(replacing.x, replacing.y, replacing.z));
                assertSame(other, fixture.world.getBlock(adding.x, adding.y, adding.z));
                assertSame(chest, fixture.world.getBlock(neighbor.x, neighbor.y, neighbor.z));
                assertEquals(3, fixture.world.getBlockMetadata(neighbor.x, neighbor.y, neighbor.z));
                assertSame(inventory, fixture.world.getTileEntity(neighbor.x, neighbor.y, neighbor.z));
                assertEquals(before, BlueprintState.full(inventory));
                assertEquals(0, count(fixture.player, Item.getItemFromBlock(chest)));
                assertEquals(
                    0,
                    count(
                        fixture.player,
                        inventory.getStackInSlot(2)
                            .getItem()));
                assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));
                assertEquals(1, count(fixture.player, Item.getItemFromBlock(other)));
            }
    }

    @Test
    public void ignoredAirDoesNotValidateUnrelatedUnsupportedTilesOrProtectedPositions() throws Exception {
        for (boolean protectedPosition : new boolean[] { false, true }) {
            Fixture fixture = new Fixture();
            fixture.player.capabilities.isCreativeMode = true;
            BlockPos neighbor = new BlockPos(1, 64, 0);
            fixture.world.setBlock(neighbor.x, neighbor.y, neighbor.z, other, 0, 2);
            TileEntity unrelated = new TileEntity();
            fixture.world.setTileEntity(neighbor.x, neighbor.y, neighbor.z, unrelated);
            if (protectedPosition) fixture.world.denied = neighbor;
            BlueprintData blueprint = data(
                cell(casing, 0),
                new BlueprintData.Cell(new BlockPos(1, 0, 0), "minecraft:air", 0, null, new NBTTagCompound()),
                new BlueprintData.Cell(new BlockPos(0, 300, 0), "minecraft:air", 0, null, new NBTTagCompound()));
            BlueprintPlan plan = new BlueprintPlan(fixture.player, blueprint, new BlockPos(0, 64, 0), 0);
            assertEquals(1, plan.changes.size());
            assertEquals(0, plan.excluded);
            assertTrue(BlueprintPlacement.execute(fixture.player, plan).complete);
            assertSame(casing, fixture.world.getBlock(0, 64, 0));
            assertSame(other, fixture.world.getBlock(neighbor.x, neighbor.y, neighbor.z));
            assertSame(unrelated, fixture.world.getTileEntity(neighbor.x, neighbor.y, neighbor.z));
        }
    }

    @Test
    public void airOnlyBlueprintNeverOffersOrExecutesDemolition() throws Exception {
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, chest, 2, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        inventory.setInventorySlotContents(1, ToolBagTestItems.ordinary(4));
        NBTTagCompound before = BlueprintState.full(inventory);
        BlueprintData blueprint = data(
            new BlueprintData.Cell(new BlockPos(0, 0, 0), "minecraft:air", 0, null, new NBTTagCompound()));
        BlueprintPlan plan = new BlueprintPlan(fixture.player, blueprint, new BlockPos(0, 64, 0), 0);
        assertTrue(plan.changes.isEmpty());
        assertTrue(plan.selection.groups.isEmpty());
        assertTrue(plan.bill.entries.isEmpty());
        assertTrue(plan.returns.entries.isEmpty());
        NBTTagCompound summary = BlueprintSummary.create(plan, 1, "");
        assertFalse(summary.getBoolean("ready"));
        assertEquals(
            0,
            summary.getTagList("rows", 10)
                .tagCount());
        assertEquals(0, BlueprintPlacement.execute(fixture.player, plan).placed);
        assertSame(chest, fixture.world.getBlock(0, 64, 0));
        assertSame(inventory, fixture.world.getTileEntity(0, 64, 0));
        assertEquals(before, BlueprintState.full(inventory));
    }

    @Test
    public void partialPlacementInitializesNativeGtHatchAndRestoresItsInventory() throws Exception {
        nativeGtPlacement(false);
    }

    @Test
    public void neiLayoutPlacesNativeGtHatchWithoutInventingInventoryRequirements() throws Exception {
        nativeGtPlacement(true);
    }

    @Test
    public void reapplyingBlueprintWakesNativeGtHatchAfterIdleTickSuppression() throws Exception {
        nativeGtPlacement(false, NativeCopy.IDLE_HATCH, false);
    }

    @Test
    public void hotComputerRackCopiesAllFourPhysicalSlotsAndSurvivalRemovalReturnsPaidModules() throws Exception {
        nativeGtPlacement(false, NativeCopy.HOT_RACK, false);
    }

    @Test
    public void activeComputerRackCaptureKeepsModulesWithoutChangingTheRunningSource() throws Exception {
        nativeGtPlacement(false, NativeCopy.ACTIVE_RACK, false);
    }

    @Test
    public void creativeComputerRackCopyNeedsNoModulesButStillRestoresTheirExactSlots() throws Exception {
        nativeGtPlacement(false, NativeCopy.HOT_RACK, true);
    }

    @Test
    public void quantumComputerCopyRestoresInputRatiosWithoutCopyingComputationOrRunningState() throws Exception {
        nativeGtPlacement(false, NativeCopy.QUANTUM, false);
    }

    private static void nativeGtPlacement(boolean layoutOnly) throws Exception {
        nativeGtPlacement(layoutOnly, NativeCopy.HATCH, false);
    }

    private enum NativeCopy {
        HATCH,
        IDLE_HATCH,
        HOT_RACK,
        ACTIVE_RACK,
        QUANTUM
    }

    private static void nativeGtPlacement(boolean layoutOnly, NativeCopy mode, boolean creative) throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = creative;
        boolean rack = mode == NativeCopy.HOT_RACK || mode == NativeCopy.ACTIVE_RACK;
        boolean quantum = mode == NativeCopy.QUANTUM;
        field(EntityPlayer.class, "field_146106_i")
            .set(fixture.player, new com.mojang.authlib.GameProfile(fixture.player.getUniqueID(), "BlueprintTest"));
        net.minecraft.entity.DataWatcher watcher = new net.minecraft.entity.DataWatcher(fixture.player);
        watcher.addObject(0, (byte) 0);
        field(Entity.class, "dataWatcher").set(fixture.player, watcher);
        int id = 29005;
        IMetaTileEntity previous = GregTechAPI.METATILEENTITIES[id];
        Block previousMachines = GregTechAPI.sBlockMachines;
        Field minecraftHome = field(cpw.mods.fml.relauncher.FMLInjectionData.class, "minecraftHome");
        Object previousHome = minecraftHome.get(null);
        java.io.File temporaryHome = NATIVE_HOME.newFolder();
        minecraftHome.set(null, temporaryHome);
        Map<?, ?> mappings = (Map<?, ?>) field(TileEntity.class, "classToNameMap").get(null);
        boolean registerTile = !mappings.containsKey(BaseMetaTileEntity.class);
        try {
            if (registerTile) {
                Method mapping = TileEntity.class.getDeclaredMethod("addMapping", Class.class, String.class);
                mapping.setAccessible(true);
                mapping.invoke(null, BaseMetaTileEntity.class, "blueprint_test:gt_hatch");
            }
            Block machines = new Block(Material.iron) {

                @Override
                public boolean hasTileEntity(int meta) {
                    return true;
                }

                @Override
                public TileEntity createTileEntity(World world, int meta) {
                    return new BaseMetaTileEntity();
                }
            };
            register("blueprint_test:native_machines", machines, nextId++);
            Method raw = Item.itemRegistry.getClass()
                .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            raw.setAccessible(true);
            raw.invoke(
                Item.itemRegistry,
                Block.getIdFromBlock(machines),
                "blueprint_test:native_machines",
                new gregtech.common.blocks.ItemMachines(machines));
            GregTechAPI.sBlockMachines = machines;
            String threadName = Thread.currentThread()
                .getName();
            try {
                Thread.currentThread()
                    .setName("Server thread");
                GregTechAPI.METATILEENTITIES[id] = rack
                    ? new tectech.thing.metaTileEntity.hatch.MTEHatchRack(
                        "blueprint_rack_test",
                        8,
                        new String[0],
                        new ITexture[0][][])
                    : quantum ? new NativeComputer() : new NativeHatch();
            } finally {
                Thread.currentThread()
                    .setName(threadName);
            }
            BlockPos source = new BlockPos(8, 64, 0), target = new BlockPos(0, 64, 0);
            ItemStack hatch = new ItemStack(Item.getItemFromBlock(machines), 1, id);
            assertTrue(
                ((ItemBlock) hatch.getItem()).placeBlockAt(
                    hatch,
                    fixture.player,
                    fixture.world,
                    source.x,
                    source.y,
                    source.z,
                    1,
                    0.5F,
                    0.5F,
                    0.5F,
                    0));
            BaseMetaTileEntity tile = (BaseMetaTileEntity) fixture.world.getTileEntity(source.x, source.y, source.z);
            ItemStack lens = ToolBagTestItems.ordinary(rack ? 1 : 4);
            if (rack) lens.setStackDisplayName("Named rack module");
            if (!quantum) tile.setInventorySlotContents(0, lens.copy());
            if (rack) {
                tile.setInventorySlotContents(3, lens.copy());
                ((tectech.thing.metaTileEntity.hatch.MTEHatchRack) tile.getMetaTileEntity())
                    .setHeat(mode == NativeCopy.HOT_RACK ? 5000 : 0);
                tile.setActive(mode == NativeCopy.ACTIVE_RACK);
                assertEquals(0, tile.getSizeInventory());
            }
            if (quantum) {
                NativeComputer computer = (NativeComputer) tile.getMetaTileEntity();
                assertTrue(computer.parametrization.trySetParameters(0, 2.75, 1.5));
                computer.parametrization.getGroup(0).parameterOut[0].set(5500);
                computer.parametrization.getGroup(0).parameterOut[1].set(123456);
                computer.mMaxProgresstime = 20;
                computer.mProgresstime = 7;
                computer.ePowerPass = computer.eSafeVoid = true;
            }
            BlueprintData.Cell captured = BlueprintState.capture(fixture.world, source, source, fixture.player);
            if (rack) {
                assertEquals(
                    2,
                    BlueprintState.contents(captured.settings)
                        .size());
                assertEquals(
                    4,
                    captured.settings.getTagList("inventories", 10)
                        .getCompoundTagAt(0)
                        .getTagList("slots", 10)
                        .tagCount());
                assertEquals(0, tile.getSizeInventory());
                assertEquals(
                    mode == NativeCopy.HOT_RACK ? 5000 : 0,
                    ((tectech.thing.metaTileEntity.hatch.MTEHatchRack) tile.getMetaTileEntity()).getHeat());
                assertEquals(mode == NativeCopy.ACTIVE_RACK, tile.isActive());
                assertEquals(1, tile.getStackInSlot(0).stackSize);
                assertEquals(1, tile.getStackInSlot(3).stackSize);
            }
            if (quantum) {
                assertEquals(
                    2.75,
                    captured.settings.getCompoundTag("config")
                        .getCompoundTag("eParamsInD")
                        .getDouble("0"),
                    0);
                assertEquals(
                    1.5,
                    captured.settings.getCompoundTag("config")
                        .getCompoundTag("eParamsInD")
                        .getDouble("10"),
                    0);
                assertFalse(
                    captured.settings.getCompoundTag("config")
                        .hasKey("eParamsOutD"));
            }
            if (layoutOnly) captured.settings.removeTag("inventories");
            BlueprintData data = BlueprintData.decode(data(captured, cell(casing, 1)).encode());
            BaseMetaTileEntity reused = null;
            if (mode == NativeCopy.IDLE_HATCH) {
                assertTrue(
                    ((ItemBlock) hatch.getItem()).placeBlockAt(
                        hatch,
                        fixture.player,
                        fixture.world,
                        target.x,
                        target.y,
                        target.z,
                        1,
                        0.5F,
                        0.5F,
                        0.5F,
                        0));
                reused = (BaseMetaTileEntity) fixture.world.getTileEntity(target.x, target.y, target.z);
                fixture.world.loadedTileEntityList = new ArrayList<>();
                field(World.class, "field_147483_b").set(fixture.world, new ArrayList<>());
                reused.tryDisableTicking();
                assertTrue(reused.isTickDisabled());
                reused.onChunkUnload();
            }
            if (!creative) {
                fixture.player.inventory.setInventorySlotContents(0, hatch.copy());
                if (!quantum) {
                    ItemStack stock = lens.copy();
                    stock.stackSize = rack ? 2 : lens.stackSize;
                    fixture.player.inventory.setInventorySlotContents(1, stock);
                }
            }
            BlueprintPlacement.Result result = BlueprintPlacement
                .execute(fixture.player, new BlueprintPlan(fixture.player, data, target, 0));
            assertEquals(creative, result.complete);
            BaseMetaTileEntity placed = (BaseMetaTileEntity) fixture.world.getTileEntity(target.x, target.y, target.z);
            assertEquals(id, placed.getMetaTileID());
            if (reused != null) {
                assertSame(reused, placed);
                assertFalse(
                    "Reloading GT NBT resets its first-tick timer and must resume ticking",
                    placed.isTickDisabled());
                assertTrue(
                    "The native world tick list must contain the reconfigured hatch",
                    fixture.world.loadedTileEntityList.contains(placed));
            }
            if (quantum) {
                NBTTagCompound saved = BlueprintState.full(placed);
                assertEquals(
                    2.75,
                    saved.getCompoundTag("eParamsInD")
                        .getDouble("0"),
                    0);
                assertEquals(
                    1.5,
                    saved.getCompoundTag("eParamsInD")
                        .getDouble("10"),
                    0);
                assertEquals(
                    0,
                    saved.getCompoundTag("eParamsOutD")
                        .getDouble("0"),
                    0);
                assertEquals(
                    0,
                    saved.getCompoundTag("eParamsOutD")
                        .getDouble("10"),
                    0);
                assertEquals(0, saved.getInteger("mProgresstime"));
                assertEquals(0, saved.getInteger("mMaxProgresstime"));
                assertTrue(saved.getBoolean("ePass"));
                assertTrue(saved.getBoolean("eVoid"));
                BlueprintData.Cell actual = BlueprintState.capture(fixture.world, target, target, fixture.player);
                assertTrue(BlueprintState.restored(captured, actual));
                ((NativeComputer) placed.getMetaTileEntity()).parametrization.trySetParameters(0, 1, 1);
                assertFalse(
                    BlueprintState
                        .restored(captured, BlueprintState.capture(fixture.world, target, target, fixture.player)));
            } else if (layoutOnly) assertNull(placed.getStackInSlot(0));
            else assertEquals(rack ? 1 : 4, placed.getStackInSlot(0).stackSize);
            assertEquals(reused == null ? 0 : 1, count(fixture.player, hatch.getItem()));
            assertEquals(layoutOnly ? 4 : 0, count(fixture.player, lens.getItem()));
            if (rack) {
                assertNull(placed.getStackInSlot(1));
                assertNull(placed.getStackInSlot(2));
                assertEquals(1, placed.getStackInSlot(3).stackSize);
                assertTrue(BlueprintState.matches(lens, placed.getStackInSlot(0)));
                assertTrue(BlueprintState.matches(lens, placed.getStackInSlot(3)));
                assertEquals(
                    0,
                    ((tectech.thing.metaTileEntity.hatch.MTEHatchRack) placed.getMetaTileEntity()).getHeat());
                assertFalse(placed.isActive());
                ((tectech.thing.metaTileEntity.hatch.MTEHatchRack) placed.getMetaTileEntity()).setHeat(5000);
                BlueprintData onlyRack = data(captured);
                BlueprintSelection selection = new BlueprintSelection(fixture.world, onlyRack, target, 0);
                BlueprintPlacement.execute(
                    fixture.player,
                    new BlueprintPlan(fixture.player, onlyRack, target, 0, selection, BlueprintOperation.DELETE));
                assertTrue(fixture.world.isAirBlock(target.x, target.y, target.z));
                assertEquals(2, count(fixture.player, lens.getItem()));
                assertEquals(1, count(fixture.player, hatch.getItem()));
                assertEquals(1, tile.getStackInSlot(0).stackSize);
                assertEquals(1, tile.getStackInSlot(3).stackSize);
            }
        } finally {
            GregTechAPI.METATILEENTITIES[id] = previous;
            GregTechAPI.sBlockMachines = previousMachines;
            minecraftHome.set(null, previousHome);
            if (registerTile) {
                ((Map<?, ?>) field(TileEntity.class, "classToNameMap").get(null)).remove(BaseMetaTileEntity.class);
                ((Map<?, ?>) field(TileEntity.class, "nameToClassMap").get(null)).remove("blueprint_test:gt_hatch");
            }
        }
    }

    @Test
    public void creativePlacesWithoutAnyMaterialsAndReturnsReplacedBlocks() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = true;
        fixture.world.setBlock(0, 64, 0, other, 0, 2);
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data(cell(casing, 0)), new BlockPos(0, 64, 0), 0);
        BlueprintPlacement.execute(fixture.player, plan);
        assertSame(casing, fixture.world.getBlock(0, 64, 0));
        assertEquals(1, count(fixture.player, Item.getItemFromBlock(other)));
        assertFalse(BlueprintPlacement.active());
        assertFalse(fixture.world.captureBlockSnapshots);
    }

    @Test
    public void confirmationKeepsGroundAndFacingAfterPlayerMovesAndLooksElsewhere() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = true;
        MachineBlueprintItem previousTool = FactoryAutomation.blueprintTool;
        try {
            FactoryAutomation.blueprintTool = ToolBagTestItems.register(new MachineBlueprintItem());
            ItemStack tool = new ItemStack(FactoryAutomation.blueprintTool);
            BlueprintTool.toggleRotationFollow(fixture.player, tool);
            BlueprintTool.save(
                tool,
                new BlueprintData(
                    "test",
                    Arrays.asList(cell(casing, 0), cell(casing, -1), cell(casing, -2)),
                    false,
                    5));
            fixture.player.inventory.setInventorySlotContents(0, tool);
            fixture.player.rotationYaw = 0;
            BlockPos origin = BlueprintTool.anchor(fixture.player, tool);
            ContainerBlueprint confirmation = new ContainerBlueprint(false, fixture.player, origin);
            for (int tick = 0; tick < 20; tick++) confirmation.detectAndSendChanges();
            assertTrue(confirmation.summary.getBoolean("ready"));
            assertEquals(3, confirmation.summary.getInteger("rotation"));

            fixture.player.rotationYaw = 90;
            fixture.player.posX += 10;
            fixture.world.ground = new MovingObjectPosition(1, 90, 1, 1, Vec3.createVectorHelper(1.5, 91, 1.5));
            for (int tick = 0; tick < 20; tick++) confirmation.detectAndSendChanges();
            assertTrue(confirmation.summary.getBoolean("ready"));
            assertEquals(3, confirmation.summary.getInteger("rotation"));
            assertEquals(0, BlueprintTool.projectionRotation(fixture.player, tool, BlueprintTool.read(tool)));
            assertNotEquals(origin, BlueprintTool.anchor(fixture.player, tool));
            assertEquals(origin, confirmation.projectionAnchor());
            assertArrayEquals(new int[] { origin.x, origin.y, origin.z }, confirmation.summary.getIntArray("origin"));

            BlueprintPlacement.execute(
                fixture.player,
                new BlueprintPlan(
                    fixture.player,
                    BlueprintTool.read(tool),
                    origin,
                    confirmation.summary.getInteger("rotation")));
            assertSame(casing, fixture.world.getBlock(origin.x - 1, 64, origin.z - 1));
            assertSame(casing, fixture.world.getBlock(origin.x - 1, 64, origin.z));
            assertSame(casing, fixture.world.getBlock(origin.x - 1, 64, origin.z + 1));
            assertSame(Blocks.air, fixture.world.getBlock(origin.x, 64, origin.z));
        } finally {
            FactoryAutomation.blueprintTool = previousTool;
        }
    }

    @Test
    public void matchingControllerAnchorsEveryRotationAtItsSavedCellIncludingRegionBlueprints() throws Exception {
        Fixture fixture = new Fixture();
        String threadName = Thread.currentThread()
            .getName();
        RunningController machine;
        try {
            Thread.currentThread()
                .setName("Server thread");
            machine = new RunningController();
        } finally {
            Thread.currentThread()
                .setName(threadName);
        }
        RunningTile tile = allocate(RunningTile.class);
        tile.setMetaTileID((short) 42);
        field(BaseMetaTileEntity.class, "mMetaTileEntity").set(tile, machine);
        machine.setBaseMetaTileEntity(tile);
        BlockPos hit = new BlockPos(7, 64, -3), relative = new BlockPos(2, 1, -1);
        fixture.world.setBlock(hit.x, hit.y, hit.z, casing, 0, 2);
        fixture.world.setTileEntity(hit.x, hit.y, hit.z, tile);
        fixture.world.ground = new MovingObjectPosition(hit.x, hit.y, hit.z, 2, Vec3.createVectorHelper(7.5, 64.5, -3));
        NBTTagCompound settings = new NBTTagCompound();
        settings.setString("adapter", "gt");
        settings.setInteger("machine", 42);
        settings.setBoolean("mainController", true);
        BlueprintData data = new BlueprintData(
            "region",
            Arrays.asList(
                new BlueprintData.Cell(
                    relative,
                    "blueprint_test:casing",
                    0,
                    new ItemStack(Item.getItemFromBlock(casing)),
                    settings),
                cell(casing, -8)),
            false,
            5);
        ItemStack tool = ToolBagTestItems.ordinary(1);
        for (int turns = 0; turns < 4; turns++) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("rotation", turns);
            tag.setBoolean("machineFollowRotation", true);
            tag.setInteger("left", 20);
            tag.setInteger("up", 10);
            BlueprintTool.write(tool, tag);
            int rotation = BlueprintTool.projectionRotation(fixture.player, tool, data);
            assertEquals(Math.floorMod(3 + turns, 4), rotation);
            BlockPos origin = BlueprintTool.anchor(fixture.player, tool, data, rotation);
            assertEquals(hit, data.place(relative, origin, rotation));
            // Moving the player does not move the controller while the same target remains in focus.
            fixture.player.posX += 3;
            fixture.player.rotationYaw += 30;
            assertEquals(origin, BlueprintTool.anchor(fixture.player, tool, data, rotation));
        }
        BlueprintTool.save(tool, data);
        for (var facing : com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing.VALUES) {
            field(MTEEnhancedMultiBlockBase.class, "mExtendedFacing").set(machine, facing);
            NBTTagCompound spatial = BlueprintTool.tag(tool);
            spatial.setInteger("rotation", 0);
            BlueprintTool.write(tool, spatial);
            int rotation = BlueprintTool.projectionRotation(fixture.player, tool, data);
            assertEquals(
                facing.getDirection()
                    .ordinal(),
                BlueprintGeometry.facing(data.frontFacing, rotation));
            BlockPos origin = BlueprintTool.anchor(fixture.player, tool, data, rotation);
            assertEquals(hit, data.place(relative, origin, rotation));
            assertTrue(BlueprintTool.toggleFixed(fixture.player, tool));
            assertEquals(rotation, BlueprintTool.projectionRotation(fixture.player, tool, data));
            assertEquals(origin, BlueprintTool.anchor(fixture.player, tool, data, rotation));
            assertFalse(BlueprintTool.toggleFixed(fixture.player, tool));
            BlueprintTool.toggleRotationFollow(fixture.player, tool);
            assertEquals(rotation, BlueprintTool.projectionRotation(fixture.player, tool, data));
            assertEquals(origin, BlueprintTool.anchor(fixture.player, tool, data, rotation));
            BlueprintTool.adjust(tool, 7);
            assertEquals(
                BlueprintRotation.turn(rotation, 1),
                BlueprintTool.projectionRotation(fixture.player, tool, data));
            BlueprintTool.adjust(tool, 8);
            BlueprintTool.toggleRotationFollow(fixture.player, tool);
        }
        NBTTagCompound disabled = BlueprintTool.tag(tool);
        disabled.setBoolean("disableFocus", true);
        BlueprintTool.write(tool, disabled);
        assertNotEquals(hit, data.place(relative, BlueprintTool.anchor(fixture.player, tool, data, 0), 0));
        disabled.setBoolean("disableFocus", false);
        BlueprintTool.write(tool, disabled);
        tile.setMetaTileID((short) 43);
        assertNotEquals(hit, data.place(relative, BlueprintTool.anchor(fixture.player, tool, data, 0), 0));
        tile.setMetaTileID((short) 42);
        disabled.setBoolean("machineFollowRotation", false);
        BlueprintTool.write(tool, disabled);
        BlockPos source = new BlockPos(-12, 90, 24);
        BlueprintTool.save(tool, data, fixture.player, source);
        assertFalse(BlueprintTool.focusEnabled(tool));
        assertEquals(source, BlueprintTool.anchor(fixture.player, tool));
        fixture.player.posX += 4;
        fixture.player.rotationYaw += 180;
        assertEquals(new BlockPos(source.x + 4, source.y, source.z), BlueprintTool.anchor(fixture.player, tool));
        assertNotEquals(hit, data.place(relative, BlueprintTool.anchor(fixture.player, tool), 0));
    }

    @Test
    public void rectangularBlueprintActuallyPlacesAroundItsCenterInsteadOfItsCaptureCorner() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = true;
        ArrayList<BlueprintData.Cell> cells = new ArrayList<>();
        for (BlockPos p : BlueprintGeometry.region(new BlockPos(0, 0, 0), new BlockPos(2, 0, 4))) {
            Block block = p.equals(new BlockPos(0, 0, 0)) ? other : casing;
            cells.add(
                new BlueprintData.Cell(
                    p,
                    Block.blockRegistry.getNameForObject(block),
                    0,
                    new ItemStack(Item.getItemFromBlock(block)),
                    new NBTTagCompound()));
        }
        BlueprintData data = BlueprintData.decode(new BlueprintData("rectangle", cells).encode());
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 1);
        assertEquals(15, plan.added);
        assertEquals(new BlockPos(3, 64, 1), plan.changes.get(0).position);
        BlueprintPlacement.execute(fixture.player, plan);
        for (int x = -1; x <= 3; x++) for (int z = 1; z <= 3; z++)
            assertSame(x == 3 && z == 1 ? other : casing, fixture.world.getBlock(x, 64, z));
        assertSame(Blocks.air, fixture.world.getBlock(0, 64, 0));
        assertSame(Blocks.air, fixture.world.getBlock(4, 64, 2));
        assertSame(Blocks.air, fixture.world.getBlock(0, 64, 4));
    }

    @Test
    public void tallMachineActuallyPlacesAboveTheLookedAtSurfaceAndClearOfThePlayer() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = true;
        fixture.player.posX = -10.3;
        fixture.player.posZ = 20.8;
        fixture.player.rotationYaw = 32;
        fixture.player.rotationPitch = 45;
        fixture.world.ground = new MovingObjectPosition(1, 72, 3, 1, Vec3.createVectorHelper(1.5, 73, 3.5));
        BlueprintData data = data(cell(casing, new BlockPos(-15, -24, -29)), cell(casing, new BlockPos(22, 10, 35)));
        ItemStack tool = ToolBagTestItems.ordinary(1);
        BlueprintTool.toggleRotationFollow(fixture.player, tool);
        int turns = BlueprintTool.projectionRotation(fixture.player, tool, data);
        BlockPos anchor = BlueprintTool.anchor(fixture.player, tool, data, turns);
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data, anchor, turns);
        BlueprintPlacement.execute(fixture.player, plan);
        double forwardX = -Math.sin(Math.toRadians(fixture.player.rotationYaw));
        double forwardZ = Math.cos(Math.toRadians(fixture.player.rotationYaw));
        int lowest = Integer.MAX_VALUE;
        for (BlueprintData.Cell cell : data.cells) {
            BlockPos p = data.place(cell.relative, anchor, turns);
            lowest = Math.min(lowest, p.y);
            assertSame(casing, fixture.world.getBlock(p.x, p.y, p.z));
            for (int x : new int[] { p.x, p.x + 1 }) for (int z : new int[] { p.z, p.z + 1 })
                assertTrue((x - fixture.player.posX) * forwardX + (z - fixture.player.posZ) * forwardZ >= 4 - 1.0e-7);
        }
        assertEquals(73, lowest);
        assertEquals(65.62, fixture.world.traceStart.yCoord, 1.0e-6);
        assertEquals(64, fixture.world.traceStart.distanceTo(fixture.world.traceEnd), 1.0e-4);
    }

    @Test
    public void airUsesFeetForTheLowestLayerAndKeyboardOffsetsResetToTheGroundAlignedDefault() throws Exception {
        Fixture fixture = new Fixture();
        BlueprintData data = data(cell(casing, new BlockPos(-4, 10, 20)), cell(casing, new BlockPos(4, 50, 40)));
        ItemStack tool = ToolBagTestItems.ordinary(1);
        BlueprintTool.toggleRotationFollow(fixture.player, tool);
        BlueprintTool.save(tool, data);
        BlockPos base = BlueprintTool.anchor(fixture.player, tool);
        assertEquals(64, base.y + data.rotatedMinimum(0).y);
        BlueprintTool.adjust(tool, 0);
        BlueprintTool.adjust(tool, 2);
        BlueprintTool.adjust(tool, 4);
        assertEquals(new BlockPos(base.x + 1, base.y + 1, base.z + 1), BlueprintTool.anchor(fixture.player, tool));
        fixture.world.ground = new MovingObjectPosition(0, 90, 6, 1, Vec3.createVectorHelper(0.5, 91, 6.5));
        assertEquals(92, BlueprintTool.anchor(fixture.player, tool).y + data.rotatedMinimum(0).y);
        BlueprintTool.adjust(tool, 6);
        assertEquals(91, BlueprintTool.anchor(fixture.player, tool).y + data.rotatedMinimum(0).y);
        fixture.world.ground = null;
        assertEquals(base, BlueprintTool.anchor(fixture.player, tool));
    }

    @Test
    public void spatialPlacementKeepsPaidAndRetainedCoverDataOnTheirActualSide() throws Exception {
        Fixture fixture = new Fixture();
        ItemStack wantedItem = ToolBagTestItems.ordinary(1), retainedItem = ToolBagTestItems.ordinary(1);
        BlockPos at = new BlockPos(0, 64, 0);
        for (int index = 0; index < BlueprintRotation.COUNT; index++)
            for (boolean paid : new boolean[] { true, false }) {
                int rotation = BlueprintRotation.at(index), savedSide = 2;
                int worldSide = BlueprintGeometry.facing(savedSide, rotation);
                BlueprintPlan plan = new BlueprintPlan(
                    fixture.player,
                    data(new BlueprintData.Cell(new BlockPos(0, 0, 0), "minecraft:air", 0, null, new NBTTagCompound())),
                    at,
                    rotation);
                NBTTagCompound wanted = new NBTTagCompound(), existing = new NBTTagCompound();
                for (NBTTagCompound settings : new NBTTagCompound[] { wanted, existing }) {
                    boolean desired = settings == wanted;
                    net.minecraft.nbt.NBTTagList items = new net.minecraft.nbt.NBTTagList(),
                        covers = new net.minecraft.nbt.NBTTagList();
                    NBTTagCompound item = BlueprintState.writeItem(desired ? wantedItem : retainedItem);
                    item.setInteger("side", worldSide);
                    items.appendTag(item);
                    NBTTagCompound cover = new NBTTagCompound();
                    cover.setByte("s", (byte) (desired ? savedSide : worldSide));
                    cover.setInteger("fixtureData", desired ? 123 : 456);
                    covers.appendTag(cover);
                    settings.setTag("coverItems", items);
                    settings.setTag("covers", covers);
                }
                BlueprintData.Cell block = cell(casing, 0);
                plan.changes.add(
                    new BlueprintPlan.Change(
                        at,
                        new BlueprintData.Cell(block.relative, block.block, block.meta, block.material, wanted),
                        new BlueprintData.Cell(block.relative, block.block, block.meta, block.material, existing),
                        true));
                plan.bill.add(wantedItem, 1);
                plan.bill.entries.get(0).available = paid ? 1 : 0;
                BlueprintBuild build = new BlueprintBuild(plan);
                NBTTagCompound result = build.changes.get(0).target.settings;
                NBTTagCompound cover = result.getTagList("covers", 10)
                    .getCompoundTagAt(0);
                assertEquals(
                    1,
                    result.getTagList("covers", 10)
                        .tagCount());
                assertEquals(worldSide, BlueprintGeometry.facing(cover.getByte("s"), rotation));
                assertEquals(paid ? 123 : 456, cover.getInteger("fixtureData"));
                assertEquals(
                    worldSide,
                    result.getTagList("coverItems", 10)
                        .getCompoundTagAt(0)
                        .getInteger("side"));
            }
    }

    @Test
    public void clientAndServerEyeOffsetsTraceTheSameSurface() throws Exception {
        Fixture fixture = new Fixture();
        BlueprintData data = data(cell(casing, 0));
        ItemStack tool = ToolBagTestItems.ordinary(1);
        BlueprintTool.toggleRotationFollow(fixture.player, tool);
        fixture.player.rotationPitch = 40;
        fixture.world.ground = new MovingObjectPosition(0, 70, 3, 1, Vec3.createVectorHelper(0.5, 71, 3.5));
        BlockPos serverAnchor = BlueprintTool.anchor(fixture.player, tool, data, 0);
        Vec3 serverEyes = fixture.world.traceStart;
        Vec3 serverEnd = fixture.world.traceEnd;
        ClientEyePlayer client = allocate(ClientEyePlayer.class);
        client.worldObj = fixture.world;
        field(Entity.class, "boundingBox").set(client, fixture.player.boundingBox);
        client.posX = fixture.player.posX;
        client.posY = fixture.player.posY + 1.62F;
        client.posZ = fixture.player.posZ;
        client.rotationPitch = fixture.player.rotationPitch;
        client.eyeHeight = client.getDefaultEyeHeight();
        assertEquals(serverAnchor, BlueprintTool.anchor(client, tool, data, 0));
        assertEquals(0, serverEyes.distanceTo(fixture.world.traceStart), 1.0e-6);
        assertEquals(0, serverEnd.distanceTo(fixture.world.traceEnd), 1.0e-6);
    }

    @Test
    public void failingSecondPlacementRestoresFirstBlockAndRefundsAllPaidMaterials() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 2));
        fixture.world.setBlock(0, 64, 0, other, 0, 2);
        fixture.world.fail = new BlockPos(1, 64, 0);
        fixture.world.failBlock = casing;
        BlueprintPlan plan = new BlueprintPlan(
            fixture.player,
            data(cell(casing, 0), cell(casing, 1)),
            new BlockPos(0, 64, 0),
            0);
        assertThrows(IllegalArgumentException.class, () -> BlueprintPlacement.execute(fixture.player, plan));
        assertSame(other, fixture.world.getBlock(0, 64, 0));
        assertSame(Blocks.air, fixture.world.getBlock(1, 64, 0));
        assertEquals(2, count(fixture.player, Item.getItemFromBlock(casing)));
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(other)));
        assertFalse(BlueprintPlacement.active());
        assertFalse(fixture.world.captureBlockSnapshots);
    }

    @Test
    public void partialPlacementFailureRollsBackOnlyAttemptedPositionsAndRefundsPaidMaterials() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 2));
        fixture.world.setBlock(0, 64, 0, other, 0, 2);
        fixture.world.setBlock(2, 64, 0, other, 0, 2);
        fixture.world.fail = new BlockPos(1, 64, 0);
        fixture.world.failBlock = casing;
        BlueprintPlan plan = new BlueprintPlan(
            fixture.player,
            data(cell(casing, 0), cell(casing, 1), cell(casing, 2)),
            new BlockPos(0, 64, 0),
            0);
        assertThrows(IllegalArgumentException.class, () -> BlueprintPlacement.execute(fixture.player, plan));
        assertSame(other, fixture.world.getBlock(0, 64, 0));
        assertSame(Blocks.air, fixture.world.getBlock(1, 64, 0));
        assertSame(other, fixture.world.getBlock(2, 64, 0));
        assertEquals(2, count(fixture.player, Item.getItemFromBlock(casing)));
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(other)));
        assertFalse(BlueprintPlacement.active());
        assertFalse(BlueprintPlacement.partial());
    }

    @Test
    public void sameChestCreditsExistingItemsAndRestoresBlueprintSlotCounts() throws Exception {
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        ItemStack lens = ToolBagTestItems.ordinary(8);
        inventory.setInventorySlotContents(2, lens.copy());
        BlueprintData.Cell captured = BlueprintState
            .capture(fixture.world, new BlockPos(0, 64, 0), new BlockPos(0, 64, 0), fixture.player);
        inventory.setInventorySlotContents(2, new ItemStack(lens.getItem(), 3));
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(lens.getItem(), 5));
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data(captured), new BlockPos(0, 64, 0), 0);
        assertEquals(1, plan.kept);
        assertEquals(5, plan.bill.entries.get(0).required);
        BlueprintPlacement.execute(fixture.player, plan);
        assertSame(inventory, fixture.world.getTileEntity(0, 64, 0));
        assertEquals(8, inventory.getStackInSlot(2).stackSize);
        assertEquals(0, count(fixture.player, lens.getItem()));
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(chest)));
    }

    @Test
    public void newChestFillsOnlyAvailableContentsAndLaterRetainsThemWhenToppingUp() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos source = new BlockPos(10, 64, 0), origin = new BlockPos(0, 64, 0);
        fixture.world.setBlock(source.x, source.y, source.z, chest, 0, 2);
        ItemStack lens = ToolBagTestItems.ordinary(8);
        ((TileEntityChest) fixture.world.getTileEntity(source.x, source.y, source.z)).setInventorySlotContents(2, lens);
        BlueprintData data = data(BlueprintState.capture(fixture.world, source, source, fixture.player));
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(chest), 1));
        fixture.player.inventory.setInventorySlotContents(1, new ItemStack(lens.getItem(), 3));
        assertFalse(
            BlueprintPlacement.execute(fixture.player, new BlueprintPlan(fixture.player, data, origin, 0)).complete);
        TileEntityChest placed = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        assertEquals(3, placed.getStackInSlot(2).stackSize);
        assertEquals(0, count(fixture.player, lens.getItem()));
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(chest)));
        BlueprintPlan remaining = new BlueprintPlan(fixture.player, data, origin, 0);
        assertEquals(5, remaining.bill.entries.get(0).required);
        fixture.player.inventory.setInventorySlotContents(1, new ItemStack(lens.getItem(), 5));
        assertTrue(BlueprintPlacement.execute(fixture.player, remaining).complete);
        assertSame(placed, fixture.world.getTileEntity(0, 64, 0));
        assertEquals(8, placed.getStackInSlot(2).stackSize);
        assertEquals(
            8,
            ((TileEntityChest) fixture.world.getTileEntity(source.x, source.y, source.z)).getStackInSlot(2).stackSize);
    }

    @Test
    public void unavailableInventoryReplacementKeepsTheExistingItemInsteadOfReturningIt() throws Exception {
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        ItemStack wanted = ToolBagTestItems.ordinary(1), existing = ToolBagTestItems.ordinary(4);
        inventory.setInventorySlotContents(2, wanted);
        BlueprintData data = data(
            BlueprintState.capture(fixture.world, new BlockPos(0, 64, 0), new BlockPos(0, 64, 0), fixture.player));
        inventory.setInventorySlotContents(2, existing);
        assertFalse(
            BlueprintPlacement
                .execute(fixture.player, new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0)).complete);
        assertTrue(ItemStack.areItemStacksEqual(existing, inventory.getStackInSlot(2)));
        assertEquals(0, count(fixture.player, existing.getItem()));
    }

    @Test
    public void unavailableCapacityCardDefersExcessSlotsAndRefundsTheirPaidContents() throws Exception {
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        ExpandingChest inventory = new ExpandingChest();
        fixture.world.setTileEntity(0, 64, 0, inventory);
        ItemStack card = ToolBagTestItems.ordinary(1), pattern = ToolBagTestItems.ordinary(1);
        inventory.setInventorySlotContents(0, card);
        inventory.setInventorySlotContents(4, pattern);
        BlueprintData data = data(
            BlueprintState.capture(fixture.world, new BlockPos(0, 64, 0), new BlockPos(0, 64, 0), fixture.player));
        inventory.setInventorySlotContents(4, null);
        inventory.setInventorySlotContents(0, null);
        fixture.player.inventory.setInventorySlotContents(0, pattern.copy());
        assertFalse(
            BlueprintPlacement
                .execute(fixture.player, new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0)).complete);
        assertNull(inventory.getStackInSlot(4));
        assertEquals(1, count(fixture.player, pattern.getItem()));
        fixture.player.inventory.setInventorySlotContents(1, card.copy());
        assertTrue(
            BlueprintPlacement
                .execute(fixture.player, new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0)).complete);
        assertTrue(BlueprintState.matches(pattern, inventory.getStackInSlot(4)));
        assertEquals(0, count(fixture.player, pattern.getItem()));
    }

    private static int count(EntityPlayerMP player, Item item) {
        int count = 0;
        for (ItemStack stack : player.inventory.mainInventory)
            if (stack != null && stack.getItem() == item) count += stack.stackSize;
        return count;
    }

    @Test
    public void failureRestoresOriginalChestInventoryInsteadOfRefundingPlannedExcessTwice() throws Exception {
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        ItemStack lens = ToolBagTestItems.ordinary(8);
        inventory.setInventorySlotContents(2, lens.copy());
        BlueprintData.Cell saved = BlueprintState
            .capture(fixture.world, new BlockPos(0, 64, 0), new BlockPos(0, 64, 0), fixture.player);
        inventory.setInventorySlotContents(2, new ItemStack(lens.getItem(), 12));
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 1));
        fixture.world.fail = new BlockPos(1, 64, 0);
        fixture.world.failBlock = casing;
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data(saved, cell(casing, 1)), new BlockPos(0, 64, 0), 0);
        assertEquals(4, plan.returns.entries.get(0).required);
        assertThrows(IllegalArgumentException.class, () -> BlueprintPlacement.execute(fixture.player, plan));
        assertEquals(12, ((TileEntityChest) fixture.world.getTileEntity(0, 64, 0)).getStackInSlot(2).stackSize);
        assertEquals(0, count(fixture.player, lens.getItem()));
        assertEquals(1, count(fixture.player, Item.getItemFromBlock(casing)));
    }

    private static BlueprintData data(BlueprintData.Cell... cells) {
        return new BlueprintData("test", Arrays.asList(cells));
    }

    @Test
    public void fixedProjectionKeepsWorldPositionAndRotationButStillAcceptsNumpadOffsets() throws Exception {
        Fixture fixture = new Fixture();
        ItemStack tool = ToolBagTestItems.ordinary(1);
        BlueprintTool.toggleRotationFollow(fixture.player, tool);
        BlueprintData data = data(cell(casing, 0), cell(other, 4));
        BlueprintTool.save(tool, data);
        fixture.player.rotationYaw = 90;
        BlueprintTool.adjust(tool, 2);
        BlueprintTool.adjust(tool, 7);
        int rotation = BlueprintTool.projectionRotation(fixture.player, tool, data);
        BlockPos position = BlueprintTool.anchor(fixture.player, tool, data, rotation);
        assertTrue(BlueprintTool.toggleFixed(fixture.player, tool));
        assertEquals(position, BlueprintTool.anchor(fixture.player, tool));
        fixture.player.posX += 100;
        fixture.player.posZ -= 40;
        fixture.player.rotationYaw = 270;
        assertEquals(position, BlueprintTool.anchor(fixture.player, tool));
        assertEquals(rotation, BlueprintTool.projectionRotation(fixture.player, tool, data));
        BlueprintTool.adjust(tool, 2);
        BlueprintTool.adjust(tool, 0);
        assertEquals(
            new BlockPos(position.x, position.y + 1, position.z + 1),
            BlueprintTool.anchor(fixture.player, tool));
        BlueprintTool.adjust(tool, 7);
        assertEquals(Math.floorMod(rotation + 1, 4), BlueprintTool.projectionRotation(fixture.player, tool, data));
        BlueprintTool.adjust(tool, 6);
        assertEquals(position, BlueprintTool.anchor(fixture.player, tool));
        assertEquals(rotation, BlueprintTool.projectionRotation(fixture.player, tool, data));
        fixture.player.dimension = 1;
        assertFalse(BlueprintTool.fixed(fixture.player, tool));
        fixture.player.dimension = 0;
        assertFalse(BlueprintTool.toggleFixed(fixture.player, tool));
        assertNotEquals(position, BlueprintTool.anchor(fixture.player, tool));
        BlueprintTool.toggleFixed(fixture.player, tool);
        BlueprintTool.save(tool, data);
        assertFalse(BlueprintTool.fixed(fixture.player, tool));
    }

    @Test
    public void projectionShortcutPinsOnTheServerAndShiftUseClearsInsteadOfPinning() throws Exception {
        Fixture fixture = new Fixture();
        CapturingHandler handler = allocate(CapturingHandler.class);
        handler.packets = new ArrayList<>();
        handler.playerEntity = fixture.player;
        field(NetHandlerPlayServer.class, "netManager").set(handler, allocate(OpenBlueprintConnection.class));
        fixture.player.playerNetServerHandler = handler;
        net.minecraft.entity.DataWatcher watcher = new net.minecraft.entity.DataWatcher(fixture.player);
        watcher.addObject(0, (byte) 0);
        field(Entity.class, "dataWatcher").set(fixture.player, watcher);
        Map<?, ?> pending = (Map<?, ?>) field(BlueprintNetwork.class, "PENDING").get(null);
        MessageContext context = allocate(MessageContext.class);
        field(MessageContext.class, "netHandler").set(context, handler);
        BlueprintNetwork.RequestHandler receiver = new BlueprintNetwork.RequestHandler();
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintData saved = data(cell(casing, 0));
            BlueprintTool.save(held.stack, saved);
            BlueprintNetwork input = new BlueprintNetwork();
            TickEvent.ServerTickEvent tick = new TickEvent.ServerTickEvent(TickEvent.Phase.END);
            BlueprintNetwork.Request request = new BlueprintNetwork.Request();
            request.action = 12;
            request.slot = 1;
            receiver.onMessage(request, context);
            input.tick(tick);
            assertFalse(BlueprintTool.fixed(fixture.player, held.stack));
            request.slot = 0;
            receiver.onMessage(request, context);
            input.tick(tick);
            assertTrue(BlueprintTool.fixed(fixture.player, held.stack));
            assertSame(fixture.player.inventoryContainer, fixture.player.openContainer);
            assertEquals(saved.id, BlueprintTool.read(held.stack).id);
            BlockPos pinned = BlueprintTool.anchor(fixture.player, held.stack);
            fixture.player.posX += 20;
            fixture.player.rotationYaw += 90;
            assertEquals(pinned, BlueprintTool.anchor(fixture.player, held.stack));
            receiver.onMessage(request, context);
            input.tick(tick);
            assertFalse(BlueprintTool.fixed(fixture.player, held.stack));
            BlueprintTool.cycleOperation(held.stack);
            receiver.onMessage(request, context);
            input.tick(tick);
            assertFalse(BlueprintTool.fixed(fixture.player, held.stack));
            assertEquals(BlueprintOperation.CUT, BlueprintTool.operation(held.stack));
            fixture.player.setSneaking(true);
            fixture.world.setBlock(0, 64, 0, casing, 0, 2);
            for (boolean block : new boolean[] { false, true }) {
                BlueprintTool.save(held.stack, saved);
                BlueprintTool.start(held.stack, new BlockPos(1, 64, 1), 0);
                BlueprintTool.toggleFixed(fixture.player, held.stack);
                if (block) FactoryAutomation.blueprintTool
                    .onItemUseFirst(held.stack, fixture.player, fixture.world, 0, 64, 0, 1, 0, 0, 0);
                else FactoryAutomation.blueprintTool.onItemRightClick(held.stack, fixture.world, fixture.player);
                assertNull(BlueprintTool.read(held.stack));
                assertNull(BlueprintTool.start(held.stack, 0));
                assertFalse(BlueprintTool.fixed(fixture.player, held.stack));
                assertEquals(BlueprintOperation.CUT, BlueprintTool.operation(held.stack));
                assertSame(casing, fixture.world.getBlock(0, 64, 0));
                assertSame(fixture.player.inventoryContainer, fixture.player.openContainer);
            }
        } finally {
            pending.remove(handler);
        }
    }

    @Test
    public void excludedBlockKeepsItsConfigurationAndInventoryAndIsNotChargedOrRefunded() throws Exception {
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        inventory.setInventorySlotContents(1, ToolBagTestItems.ordinary(2));
        BlueprintData.Cell saved = BlueprintState
            .capture(fixture.world, new BlockPos(0, 64, 0), new BlockPos(0, 64, 0), fixture.player);
        BlueprintData data = data(saved, cell(casing, 1));
        BlueprintSelection choices = new BlueprintSelection(fixture.world, data, new BlockPos(0, 64, 0), 0);
        choices.set(choices.group(saved.relative), false);
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0, choices);
        fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(casing), 1));
        plan.query(fixture.player);
        assertEquals(1, plan.changes.size());
        assertEquals(1, plan.bill.entries.size());
        assertTrue(plan.returns.entries.isEmpty());
        inventory.setInventorySlotContents(1, ToolBagTestItems.ordinary(11));
        BlueprintPlacement.Result result = BlueprintPlacement.execute(fixture.player, plan);
        assertTrue(result.complete);
        assertEquals(1, result.placed);
        assertSame(inventory, fixture.world.getTileEntity(0, 64, 0));
        assertEquals(11, inventory.getStackInSlot(1).stackSize);
        assertEquals(casing, fixture.world.getBlock(1, 64, 0));
        assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));
        assertFalse(plan.selection.selected(choices.group(saved.relative)));
        choices.set(choices.group(saved.relative), true);
        assertFalse(plan.selection.selected(choices.group(saved.relative)));
    }

    @Test
    public void deselectedRowsRemainVisibleAndAllPagesShareTheCategoryChoice() throws Exception {
        Fixture fixture = new Fixture();
        java.util.List<BlueprintData.Cell> cells = new ArrayList<>();
        int firstId = 29000;
        IMetaTileEntity[] previous = Arrays.copyOfRange(GregTechAPI.METATILEENTITIES, firstId, firstId + 7);
        try {
            for (int i = 0; i < 7; i++) {
                GregTechAPI.METATILEENTITIES[firstId + i] = allocate(
                    gregtech.api.metatileentity.implementations.MTEHatchInputBus.class);
                NBTTagCompound settings = new NBTTagCompound();
                settings.setString("adapter", "gt");
                settings.setInteger("machine", firstId + i);
                cells.add(
                    new BlueprintData.Cell(
                        new BlockPos(i, 0, 0),
                        "blueprint_test:casing",
                        0,
                        new ItemStack(Item.getItemFromBlock(casing)),
                        settings));
            }
            cells.add(cell(other, 8));
            BlueprintData data = new BlueprintData("hatches", cells);
            BlueprintSelection choices = new BlueprintSelection(fixture.world, data, new BlockPos(0, 64, 0), 0);
            choices.setAll(1, false);
            assertEquals(8, choices.groups.size());
            assertTrue(choices.selected(7));
            for (int i = 0; i < 7; i++) assertFalse(choices.selected(i));
            BlueprintPlan plan = new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0, choices);
            fixture.player.capabilities.isCreativeMode = true;
            plan.query(fixture.player);
            NBTTagCompound summary = BlueprintSummary.create(plan, 1, "");
            net.minecraft.nbt.NBTTagList rows = summary.getTagList("rows", 10);
            assertEquals(8, rows.tagCount());
            for (int i = 0; i < 7; i++) {
                assertEquals(
                    4,
                    rows.getCompoundTagAt(i)
                        .getInteger("kind"));
                assertFalse(
                    rows.getCompoundTagAt(i)
                        .getBoolean("checked"));
                assertEquals(
                    0,
                    rows.getCompoundTagAt(i)
                        .getInteger("count"));
            }
            assertEquals(7, summary.getInteger("kept"));
            choices.setAll(1, true);
            assertTrue(choices.allSelected());
            choices.invert(1);
            for (int i = 0; i < 7; i++) assertFalse(choices.selected(i));
            assertTrue(choices.selected(7));
            choices.invert(1);
            assertTrue(choices.allSelected());
            choices.set(3, false);
            BlueprintSelection beforeInversion = choices.copy();
            choices.invert(1);
            for (int i = 0; i < 7; i++) assertEquals(i == 3, choices.selected(i));
            assertTrue(choices.selected(7));
            plan = new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0, choices);
            assertEquals(2, plan.changes.size());
            choices.invert(1);
            assertTrue(choices.equivalent(beforeInversion));
            assertFalse(choices.set(-2, true));
            assertFalse(choices.set(8, true));
        } finally {
            System.arraycopy(previous, 0, GregTechAPI.METATILEENTITIES, firstId, previous.length);
        }
    }

    @Test
    public void confirmationInversionRefreshesMaterialsAndOnlyReplacesPreviouslyUncheckedKind() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos origin = new BlockPos(0, 64, 0);
        BlueprintData data = data(cell(casing, 0), cell(other, 1), cell(chest, 2));
        fixture.world.setBlock(0, 64, 0, other, 0, 2);
        fixture.world.setBlock(1, 64, 0, chest, 0, 2);
        fixture.world.setBlock(2, 64, 0, casing, 0, 2);
        ItemStack lens = ToolBagTestItems.ordinary(5);
        ((TileEntityChest) fixture.world.getTileEntity(1, 64, 0)).setInventorySlotContents(2, lens.copy());
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintTool.save(held.stack, data);
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(Item.getItemFromBlock(other)));
            ContainerBlueprint confirmation = new ContainerBlueprint(false, fixture.player, origin);
            fixture.player.openContainer = confirmation;
            confirmation.lockProjectionRotation(0);
            net.minecraft.nbt.NBTTagList initial = confirmation.summary.getTagList("rows", 10);
            for (int i = 0; i < initial.tagCount(); i++) if (initial.getCompoundTagAt(i)
                .getBoolean("selectable"))
                assertTrue(
                    initial.getCompoundTagAt(i)
                        .getBoolean("checked"));
            assertTrue(confirmation.select(fixture.player, BlueprintSelection.INVERT_CATEGORY, 0, false));
            assertFalse(confirmation.summary.getBoolean("ready"));
            assertEquals(0, confirmation.summary.getInteger("missing"));
            assertEquals(0, confirmation.summary.getInteger("replaced"));
            assertTrue(confirmation.select(fixture.player, BlueprintSelection.INVERT_CATEGORY, 0, false));
            assertTrue(confirmation.select(fixture.player, 1, -1, false));
            assertTrue(confirmation.select(fixture.player, BlueprintSelection.INVERT_CATEGORY, 0, false));
            assertTrue(confirmation.summary.getBoolean("ready"));
            assertEquals(0, confirmation.summary.getInteger("missing"));
            assertEquals(1, confirmation.summary.getInteger("replaced"));
            assertEquals(2, confirmation.summary.getInteger("kept"));
            net.minecraft.nbt.NBTTagList inverted = confirmation.summary.getTagList("rows", 10);
            for (int i = 0; i < inverted.tagCount(); i++) {
                NBTTagCompound row = inverted.getCompoundTagAt(i);
                if (row.getInteger("kind") == 0)
                    assertEquals(row.getInteger("selection") == 1, row.getBoolean("checked"));
            }
            NBTTagCompound approvedSummary = (NBTTagCompound) confirmation.summary.copy();
            assertFalse(confirmation.select(fixture.player, BlueprintSelection.INVERT_CATEGORY, 4, false));
            assertFalse(confirmation.select(fixture.player, BlueprintSelection.INVERT_CATEGORY - 1, 0, false));
            fixture.player.openContainer = fixture.player.inventoryContainer;
            assertFalse(confirmation.select(fixture.player, BlueprintSelection.INVERT_CATEGORY, 0, false));
            assertEquals(approvedSummary, confirmation.summary);
            fixture.player.openContainer = confirmation;
            BlueprintPlan approved = (BlueprintPlan) field(ContainerBlueprint.class, "approved").get(confirmation);
            assertEquals(1, approved.bill.entries.size());
            assertEquals(1, approved.bill.entries.get(0).required);
            BlueprintPlacement.Result result = BlueprintPlacement.execute(fixture.player, approved);
            assertTrue(result.complete);
            assertEquals(1, result.placed);
            assertSame(other, fixture.world.getBlock(0, 64, 0));
            assertSame(other, fixture.world.getBlock(1, 64, 0));
            assertSame(casing, fixture.world.getBlock(2, 64, 0));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(other)));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(chest)));
            assertEquals(5, count(fixture.player, lens.getItem()));
        }
    }

    @Test
    public void existingHatchIsProtectedEvenWhenBlueprintWouldReplaceItWithACasing() throws Exception {
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, casing, 0, 2);
        RunningTile tile = allocate(RunningTile.class);
        gregtech.api.metatileentity.implementations.MTEHatchInputBus hatch = allocate(
            gregtech.api.metatileentity.implementations.MTEHatchInputBus.class);
        field(BaseMetaTileEntity.class, "mMetaTileEntity").set(tile, hatch);
        hatch.setBaseMetaTileEntity(tile);
        fixture.world.setTileEntity(0, 64, 0, tile);
        BlueprintData data = data(cell(other, 0), cell(casing, 1));
        BlueprintSelection choices = new BlueprintSelection(fixture.world, data, new BlockPos(0, 64, 0), 0);
        assertTrue(choices.groups.get(0).peripheral);
        assertFalse(choices.groups.get(1).peripheral);
        choices.setAll(1, false);
        BlueprintPlan plan = new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0, choices);
        assertEquals(1, plan.changes.size());
        assertSame(tile, fixture.world.getTileEntity(0, 64, 0));
    }

    @Test
    public void materialRowsAllocateSharedStockAcrossCategoriesWithoutRepeatingTheWholeBill() throws Exception {
        Fixture fixture = new Fixture();
        int id = 29001;
        IMetaTileEntity previous = GregTechAPI.METATILEENTITIES[id];
        try {
            GregTechAPI.METATILEENTITIES[id] = allocate(
                gregtech.api.metatileentity.implementations.MTEHatchInputBus.class);
            NBTTagCompound settings = new NBTTagCompound();
            settings.setString("adapter", "gt");
            settings.setInteger("machine", id);
            BlueprintData.Cell peripheral = new BlueprintData.Cell(
                new BlockPos(0, 0, 0),
                "blueprint_test:other",
                0,
                new ItemStack(Item.getItemFromBlock(other)),
                settings);
            BlueprintData data = data(peripheral, cell(other, 1), cell(other, 2));
            fixture.player.inventory.setInventorySlotContents(0, new ItemStack(Item.getItemFromBlock(other), 2));
            BlueprintSelection choices = new BlueprintSelection(fixture.world, data, new BlockPos(0, 64, 0), 0);
            BlueprintPlan plan = new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0, choices);
            plan.query(fixture.player);
            net.minecraft.nbt.NBTTagList rows = BlueprintSummary.create(plan, 1, "")
                .getTagList("rows", 10);
            assertEquals(2, rows.tagCount());
            assertEquals(
                1,
                rows.getCompoundTagAt(0)
                    .getInteger("count"));
            assertEquals(
                1,
                rows.getCompoundTagAt(0)
                    .getInteger("available"));
            assertEquals(
                2,
                rows.getCompoundTagAt(1)
                    .getInteger("count"));
            assertEquals(
                1,
                rows.getCompoundTagAt(1)
                    .getInteger("available"));
            choices.setAll(1, false);
            plan = new BlueprintPlan(fixture.player, data, new BlockPos(0, 64, 0), 0, choices);
            plan.query(fixture.player);
            rows = BlueprintSummary.create(plan, 1, "")
                .getTagList("rows", 10);
            assertEquals(
                0,
                rows.getCompoundTagAt(0)
                    .getInteger("count"));
            assertEquals(
                0,
                rows.getCompoundTagAt(0)
                    .getInteger("available"));
            assertEquals(
                2,
                rows.getCompoundTagAt(1)
                    .getInteger("count"));
            assertEquals(
                2,
                rows.getCompoundTagAt(1)
                    .getInteger("available"));
        } finally {
            GregTechAPI.METATILEENTITIES[id] = previous;
        }
    }

    @Test
    public void neiImportStripsStoredResourcesAndPrivateTileSettingsButKeepsLayoutAndFacing() throws Exception {
        String oldName = Thread.currentThread()
            .getName();
        RunningController controller;
        try {
            Thread.currentThread()
                .setName("Server thread");
            controller = new RunningController();
        } finally {
            Thread.currentThread()
                .setName(oldName);
        }
        int id = 29100;
        IMetaTileEntity previous = GregTechAPI.METATILEENTITIES[id];
        Block previousBlock = GregTechAPI.sBlockMachines;
        try {
            GregTechAPI.sBlockMachines = casing;
            GregTechAPI.METATILEENTITIES[id] = controller;
            NBTTagCompound settings = new NBTTagCompound();
            settings.setInteger("machine", id);
            settings.setString("owner", "other player");
            settings.setLong("mStoredEnergy", Long.MAX_VALUE);
            settings.setString("network", "forged");
            NBTTagCompound config = new NBTTagCompound();
            config.setByte("mFacing", (byte) 3);
            config.setInteger("amperes", Integer.MAX_VALUE);
            settings.setTag("config", config);
            ItemStack material = new ItemStack(Item.getItemFromBlock(casing), 64, id);
            material.setStackDisplayName("forged");
            BlueprintData.Cell primary = new BlueprintData.Cell(
                new BlockPos(0, 0, 0),
                "blueprint_test:casing",
                controller.getTileEntityBaseType(),
                material,
                settings);
            BlueprintData imported = BlueprintImport
                .validate(new BlueprintData("NEI machine", Arrays.asList(primary, cell(other, 3)), false, 3));
            assertNotNull(imported.controller);
            assertEquals(3, imported.frontFacing);
            assertEquals(1, imported.controller.material.stackSize);
            assertFalse(imported.controller.material.hasTagCompound());
            assertFalse(imported.controller.settings.hasKey("owner"));
            assertFalse(imported.controller.settings.hasKey("network"));
            assertFalse(imported.controller.settings.hasKey("mStoredEnergy"));
            assertFalse(
                imported.controller.settings.getCompoundTag("config")
                    .hasKey("amperes"));
            assertEquals(
                3,
                imported.controller.settings.getCompoundTag("config")
                    .getByte("mFacing"));
            assertEquals(new BlockPos(3, 0, 0), imported.cells.get(1).relative);
            settings.setInteger("machine", id + 1);
            BlueprintData invalid = new BlueprintData(
                "NEI machine",
                Collections.singletonList(
                    new BlueprintData.Cell(new BlockPos(0, 0, 0), "blueprint_test:casing", 0, material, settings)));
            assertThrows(IllegalArgumentException.class, () -> BlueprintImport.validate(invalid));
        } finally {
            GregTechAPI.METATILEENTITIES[id] = previous;
            GregTechAPI.sBlockMachines = previousBlock;
        }
    }

    @Test
    public void neiImportPreservesNativeExtendedFrameMetadataAndInteriorAir() throws Exception {
        BlockFrameBox frame = allocate(BlockFrameBox.class);
        field(Block.class, "blockMaterial").set(frame, Material.iron);
        field(Block.class, "delegate").set(
            frame,
            Block.blockRegistry.getClass()
                .getMethod("getDelegate", Object.class, Class.class)
                .invoke(Block.blockRegistry, frame, Block.class));
        int blockId = nextId++;
        register("blueprint_test:frames", frame, blockId);
        Method add = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        add.setAccessible(true);
        add.invoke(Item.itemRegistry, blockId, "blueprint_test:frames", new ItemFrames(frame));
        Fixture fixture = new Fixture();
        fixture.world.setBlock(0, 64, 0, casing, 0, 2);
        fixture.world.setBlock(2, 64, 0, frame, 347, 2);
        BlueprintData preview = BlueprintPreview.capture(
            fixture.world,
            Arrays.asList(CoordinatePacker.pack(0, 64, 0), CoordinatePacker.pack(2, 64, 0)),
            "NEI framed machine");
        assertEquals(3, preview.cells.size());
        assertTrue(
            preview.cellAt(new BlockPos(1, 0, 0))
                .air());
        BlueprintData.Cell captured = preview.cellAt(new BlockPos(2, 0, 0));
        assertEquals(347, captured.meta);
        assertEquals(347, captured.material.getItemDamage());
        BlueprintData decoded = BlueprintData.decode(preview.encode());
        // Validate the real frame mapping without requiring a full GT controller registry bootstrap.
        Method validate = BlueprintImport.class.getDeclaredMethod("validateCell", BlueprintData.Cell.class);
        validate.setAccessible(true);
        BlueprintData.Cell imported = (BlueprintData.Cell) validate.invoke(null, decoded.cellAt(new BlockPos(2, 0, 0)));
        assertEquals(347, imported.meta);
        assertEquals(captured.material.getItem(), imported.material.getItem());
        assertEquals(347, imported.material.getItemDamage());
        BlueprintData.Cell mismatched = new BlueprintData.Cell(
            captured.relative,
            captured.block,
            captured.meta,
            new ItemStack(captured.material.getItem(), 1, 348),
            captured.settings);
        BlueprintFailure rejected = assertThrows(
            BlueprintFailure.class,
            () -> BlueprintImport.validate(new BlueprintData("Forged frame", Collections.singletonList(mismatched))));
        assertEquals(
            "factoryautomation.blueprint.reason.nei_metadata",
            rejected.details()
                .getString("reason"));
        assertFalse(
            BlueprintSummary.chatMessages(rejected)
                .isEmpty());
    }

    @Test
    public void neiImportRejectsMismatchedMaterialsWithBlockPositionAndReason() {
        BlueprintData.Cell forged = new BlueprintData.Cell(
            new BlockPos(2, -1, 4),
            "blueprint_test:other",
            42,
            new ItemStack(Item.getItemFromBlock(casing)),
            new NBTTagCompound());
        BlueprintFailure failure = assertThrows(BlueprintFailure.class, () -> BlueprintImport.validate(data(forged)));
        NBTTagCompound details = failure.details();
        assertEquals("blueprint_test:other", details.getString("block"));
        assertEquals(42, details.getInteger("meta"));
        assertEquals(forged.relative.toString(), details.getString("position"));
        assertEquals("factoryautomation.blueprint.reason.nei_material", details.getString("reason"));
        assertEquals("factoryautomation.blueprint.stage.nei_import", details.getString("stage"));
    }

    @Test
    public void operationCyclesIndependentlyOfCaptureScopeAndDoesNotEraseTheSavedBlueprint() throws Exception {
        Fixture fixture = new Fixture();
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintData saved = data(cell(casing, 0));
            BlueprintTool.save(held.stack, saved);
            BlueprintTool.start(held.stack, new BlockPos(1, 64, 1), 0);
            ContainerBlueprint settings = new ContainerBlueprint(true, fixture.player, new BlockPos(0, 0, 0));
            fixture.player.openContainer = settings;
            assertEquals(BlueprintOperation.COPY, BlueprintTool.operation(held.stack));
            assertTrue(settings.enchantItem(fixture.player, 9));
            assertEquals(BlueprintOperation.CUT, BlueprintTool.operation(held.stack));
            assertFalse(BlueprintTool.canProject(held.stack));
            assertNull(BlueprintTool.start(held.stack, 0));
            assertEquals(saved.id, BlueprintTool.read(held.stack).id);
            assertEquals("cut", settings.summary.getString("operation"));
            assertTrue(settings.enchantItem(fixture.player, 0));
            assertTrue(BlueprintTool.regionMode(held.stack));
            assertTrue(settings.enchantItem(fixture.player, 9));
            assertEquals(BlueprintOperation.DELETE, BlueprintTool.operation(held.stack));
            assertTrue(BlueprintTool.regionMode(held.stack));
            assertTrue(settings.enchantItem(fixture.player, 9));
            assertEquals(BlueprintOperation.COPY, BlueprintTool.operation(held.stack));
            assertTrue(BlueprintTool.canProject(held.stack));
        }
    }

    @Test
    public void cutReturnsTheBlocksAndContentsThenSurvivalPlacementConsumesThemExactlyOnce() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos origin = new BlockPos(20, 64, -8);
        fixture.world.setBlock(origin.x, origin.y, origin.z, chest, 0, 2);
        fixture.world.setBlock(origin.x + 2, origin.y, origin.z, casing, 0, 2);
        ItemStack lens = ToolBagTestItems.ordinary(6);
        ((TileEntityChest) fixture.world.getTileEntity(origin.x, origin.y, origin.z))
            .setInventorySlotContents(7, lens.copy());
        BlueprintData data = BlueprintCapture
            .region(fixture.player, origin, new BlockPos(origin.x + 2, origin.y, origin.z));
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintTool.cycleOperation(held.stack);
            BlueprintPlan cut = removal(fixture, data, origin, BlueprintOperation.CUT);
            assertTrue(cut.bill.entries.isEmpty());
            assertEquals(2, cut.selection.groups.size());
            assertEquals(2, cut.removed);
            assertTrue(BlueprintRemoval.execute(fixture.player, held.stack, cut).complete);
            assertSame(Blocks.air, fixture.world.getBlock(origin.x, origin.y, origin.z));
            assertSame(Blocks.air, fixture.world.getBlock(origin.x + 2, origin.y, origin.z));
            assertEquals(6, count(fixture.player, lens.getItem()));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(chest)));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(casing)));
            assertEquals(BlueprintOperation.CUT, BlueprintTool.operation(held.stack));
            assertFalse(BlueprintTool.canProject(held.stack));
            BlueprintData moved = BlueprintTool.read(held.stack);
            assertEquals(origin, BlueprintTool.anchor(fixture.player, held.stack));
            assertEquals(3, moved.cells.size());
            assertTrue(
                moved.cellAt(new BlockPos(1, 0, 0))
                    .air());
            BlockPos destination = new BlockPos(40, 64, -8);
            assertTrue(
                BlueprintPlacement
                    .execute(fixture.player, new BlueprintPlan(fixture.player, moved, destination, 0)).complete);
            TileEntityChest placed = (TileEntityChest) fixture.world
                .getTileEntity(destination.x, destination.y, destination.z);
            assertEquals(6, placed.getStackInSlot(7).stackSize);
            assertSame(casing, fixture.world.getBlock(destination.x + 2, destination.y, destination.z));
            assertEquals(0, count(fixture.player, lens.getItem()));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(chest)));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));
        }
    }

    @Test
    public void consecutiveCutsKeepCutModeAndSaveTheMostRecentSelection() throws Exception {
        Fixture fixture = new Fixture();
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintTool.cycleOperation(held.stack);
            String previous = null;
            for (int x : new int[] { 0, 10 }) {
                BlockPos origin = new BlockPos(x, 64, 0);
                fixture.world.setBlock(x, 64, 0, casing, 0, 2);
                BlueprintData data = BlueprintCapture.region(fixture.player, origin, origin);
                BlueprintTool.start(held.stack, origin, 0);
                assertTrue(
                    BlueprintRemoval.execute(
                        fixture.player,
                        held.stack,
                        removal(fixture, data, origin, BlueprintOperation.CUT)).complete);
                assertEquals(BlueprintOperation.CUT, BlueprintTool.operation(held.stack));
                assertNull(BlueprintTool.start(held.stack, 0));
                assertSame(Blocks.air, fixture.world.getBlock(x, 64, 0));
                BlueprintData saved = BlueprintTool.read(held.stack);
                assertNotEquals(previous, saved.id);
                assertEquals(1, saved.cells.size());
                previous = saved.id;
            }
            assertEquals(2, count(fixture.player, Item.getItemFromBlock(casing)));
        }
    }

    @Test
    public void deletionRetainsSavedBlueprintAndExcludedChestConfigurationAndInventory() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos origin = new BlockPos(0, 64, 0);
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        fixture.world.setBlock(1, 64, 0, casing, 0, 2);
        TileEntityChest original = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        ItemStack lens = ToolBagTestItems.ordinary(7);
        original.setInventorySlotContents(1, lens.copy());
        BlueprintData data = BlueprintCapture.region(fixture.player, origin, new BlockPos(1, 64, 0));
        BlueprintSelection selection = new BlueprintSelection(fixture.world, data, origin, 0, true);
        selection.set(selection.group(new BlockPos(0, 0, 0)), false);
        BlueprintPlan deletion = new BlueprintPlan(
            fixture.player,
            data,
            origin,
            0,
            selection,
            BlueprintOperation.DELETE);
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintData previous = data(cell(other, 0));
            BlueprintTool.save(held.stack, previous);
            BlueprintTool.cycleOperation(held.stack);
            BlueprintTool.cycleOperation(held.stack);
            BlueprintTool.start(held.stack, origin, 0);
            assertTrue(BlueprintRemoval.execute(fixture.player, held.stack, deletion).complete);
            assertSame(original, fixture.world.getTileEntity(0, 64, 0));
            assertEquals(7, original.getStackInSlot(1).stackSize);
            assertSame(Blocks.air, fixture.world.getBlock(1, 64, 0));
            assertEquals(0, count(fixture.player, lens.getItem()));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(chest)));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(casing)));
            assertEquals(previous.id, BlueprintTool.read(held.stack).id);
            assertEquals(BlueprintOperation.DELETE, BlueprintTool.operation(held.stack));
            assertNull(BlueprintTool.start(held.stack, 0));
            NBTTagCompound summary = BlueprintSummary.create(deletion, 1, "");
            assertEquals("delete", summary.getString("operation"));
            assertEquals(1, summary.getInteger("removed"));
            assertEquals(1, summary.getInteger("kept"));
            assertEquals(0, summary.getInteger("missing"));
            assertEquals(
                5,
                summary.getTagList("rows", 10)
                    .tagCount());
        }
    }

    @Test
    public void failedCutRestoresInventoriesAndKeepsThePreviousBlueprintWithoutRefunds() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos origin = new BlockPos(0, 64, 0);
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        fixture.world.setBlock(1, 64, 0, casing, 0, 2);
        ItemStack lens = ToolBagTestItems.ordinary(8);
        ((TileEntityChest) fixture.world.getTileEntity(0, 64, 0)).setInventorySlotContents(2, lens.copy());
        BlueprintData data = BlueprintCapture.region(fixture.player, origin, new BlockPos(1, 64, 0));
        BlueprintPlan cut = removal(fixture, data, origin, BlueprintOperation.CUT);
        fixture.world.fail = new BlockPos(1, 64, 0);
        fixture.world.failBlock = Blocks.air;
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintTool.save(held.stack, data(cell(other, 0)));
            BlueprintTool.cycleOperation(held.stack);
            NBTTagCompound before = (NBTTagCompound) held.stack.getTagCompound()
                .copy();
            assertThrows(
                IllegalArgumentException.class,
                () -> BlueprintRemoval.execute(fixture.player, held.stack, cut));
            assertEquals(before, held.stack.getTagCompound());
            assertSame(chest, fixture.world.getBlock(0, 64, 0));
            assertSame(casing, fixture.world.getBlock(1, 64, 0));
            assertEquals(8, ((TileEntityChest) fixture.world.getTileEntity(0, 64, 0)).getStackInSlot(2).stackSize);
            assertEquals(0, count(fixture.player, lens.getItem()));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(chest)));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));
            assertFalse(BlueprintPlacement.active());
        }
    }

    @Test
    public void changedInventoryAndNewlyProtectedPositionRejectRemovalBeforeAnyWorldChange() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos origin = new BlockPos(0, 64, 0);
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        TileEntityChest inventory = (TileEntityChest) fixture.world.getTileEntity(0, 64, 0);
        ItemStack lens = ToolBagTestItems.ordinary(2);
        inventory.setInventorySlotContents(0, lens.copy());
        BlueprintData data = BlueprintCapture.region(fixture.player, origin, origin);
        BlueprintPlan deletion = removal(fixture, data, origin, BlueprintOperation.DELETE);
        inventory.setInventorySlotContents(0, new ItemStack(lens.getItem(), 3));
        assertThrows(IllegalArgumentException.class, () -> BlueprintPlacement.execute(fixture.player, deletion));
        assertSame(inventory, fixture.world.getTileEntity(0, 64, 0));
        assertEquals(3, inventory.getStackInSlot(0).stackSize);
        assertEquals(0, count(fixture.player, lens.getItem()));
        BlueprintPlan refreshed = removal(fixture, data, origin, BlueprintOperation.DELETE);
        fixture.world.denied = origin;
        BlueprintPlan approved = refreshed;
        assertThrows(IllegalArgumentException.class, () -> BlueprintPlacement.execute(fixture.player, approved));
        assertSame(inventory, fixture.world.getTileEntity(0, 64, 0));
        assertEquals(3, inventory.getStackInSlot(0).stackSize);
    }

    @Test
    public void wholeMachineRemovalDoesNotRequireTheDeletedMachineToRemainFormed() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos origin = new BlockPos(0, 64, 0);
        fixture.world.setBlock(0, 64, 0, casing, 0, 2);
        BlueprintData machine = new BlueprintData("formed machine", Collections.singletonList(cell(casing, 0)), true);
        BlueprintPlan deletion = removal(fixture, machine, origin, BlueprintOperation.DELETE);
        assertTrue(BlueprintPlacement.execute(fixture.player, deletion).complete);
        assertSame(Blocks.air, fixture.world.getBlock(0, 64, 0));
        assertEquals(1, count(fixture.player, Item.getItemFromBlock(casing)));
    }

    @Test
    public void partialCutOnlySavesSelectedBlocksAndKeepsExcludedPositionsOutOfTheNewBlueprint() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos origin = new BlockPos(0, 64, 0);
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        fixture.world.setBlock(2, 64, 0, casing, 0, 2);
        BlueprintData data = BlueprintCapture.region(fixture.player, origin, new BlockPos(2, 64, 0));
        BlueprintSelection selection = new BlueprintSelection(fixture.world, data, origin, 0, true);
        selection.set(selection.group(new BlockPos(0, 0, 0)), false);
        BlueprintPlan cut = new BlueprintPlan(fixture.player, data, origin, 0, selection, BlueprintOperation.CUT);
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintTool.cycleOperation(held.stack);
            assertTrue(BlueprintRemoval.execute(fixture.player, held.stack, cut).complete);
            assertSame(chest, fixture.world.getBlock(0, 64, 0));
            assertSame(Blocks.air, fixture.world.getBlock(2, 64, 0));
            BlueprintData moved = BlueprintTool.read(held.stack);
            assertEquals(1, moved.cells.size());
            assertNull(moved.cellAt(new BlockPos(0, 0, 0)));
            assertNull(moved.cellAt(new BlockPos(1, 0, 0)));
            assertEquals(new BlockPos(2, 0, 0), moved.cells.get(0).relative);
            assertFalse(moved.machineCapture);
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(casing)));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(chest)));
        }
    }

    @Test
    public void cancelledRemovalScreenDoesNotEraseTheStoredBlueprintOrTouchTheSource() throws Exception {
        Fixture fixture = new Fixture();
        BlockPos origin = new BlockPos(0, 64, 0);
        fixture.world.setBlock(0, 64, 0, casing, 0, 2);
        BlueprintData captured = BlueprintCapture.region(fixture.player, origin, origin);
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintData previous = data(cell(other, 0));
            BlueprintTool.save(held.stack, previous);
            BlueprintTool.cycleOperation(held.stack);
            ContainerBlueprint confirmation = new ContainerBlueprint(
                fixture.player,
                captured,
                origin,
                BlueprintOperation.CUT);
            fixture.player.openContainer = confirmation;
            confirmation.detectAndSendChanges();
            confirmation.onContainerClosed(fixture.player);
            assertSame(casing, fixture.world.getBlock(0, 64, 0));
            assertEquals(previous.id, BlueprintTool.read(held.stack).id);
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));
            assertEquals(BlueprintOperation.CUT, BlueprintTool.operation(held.stack));
        }
    }

    @Test
    public void creativeDeletionAlsoRecoversInventoryAndDoesNotNeedAnyMaterialSource() throws Exception {
        Fixture fixture = new Fixture();
        fixture.player.capabilities.isCreativeMode = true;
        BlockPos origin = new BlockPos(0, 64, 0);
        fixture.world.setBlock(0, 64, 0, chest, 0, 2);
        ItemStack lens = ToolBagTestItems.ordinary(4);
        ((TileEntityChest) fixture.world.getTileEntity(0, 64, 0)).setInventorySlotContents(1, lens.copy());
        BlueprintData captured = BlueprintCapture.region(fixture.player, origin, origin);
        BlueprintPlan deletion = removal(fixture, captured, origin, BlueprintOperation.DELETE);
        deletion.query(fixture.player);
        assertTrue(deletion.bill.entries.isEmpty());
        assertTrue(
            BlueprintSummary.create(deletion, 1, "")
                .getBoolean("ready"));
        assertTrue(BlueprintPlacement.execute(fixture.player, deletion).complete);
        assertSame(Blocks.air, fixture.world.getBlock(0, 64, 0));
        assertEquals(4, count(fixture.player, lens.getItem()));
        assertEquals(1, count(fixture.player, Item.getItemFromBlock(chest)));
    }

    @Test
    public void placementConfirmationDefaultsOnAndDirectPlacementReportsMissingItemsInChat() throws Exception {
        Fixture fixture = new Fixture(true);
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintTool
                .save(held.stack, data(cell(casing, 0), cell(other, 1)), fixture.player, new BlockPos(10, 64, 0));
            assertTrue(BlueprintTool.confirmsPlacement(held.stack));
            BlueprintPlacement.use(fixture.player, null);
            assertTrue(fixture.player.openContainer instanceof ContainerBlueprint);
            assertSame(Blocks.air, fixture.world.getBlock(10, 64, 0));
            fixture.player.closeScreen();
            ContainerBlueprint settings = new ContainerBlueprint(true, fixture.player, new BlockPos(0, 0, 0));
            fixture.player.openContainer = settings;
            for (int tick = 0; tick < 20; tick++) settings.detectAndSendChanges();
            assertTrue(settings.summary.getBoolean("confirmPlacement"));
            assertTrue(settings.enchantItem(fixture.player, ContainerBlueprint.CONFIRM_PLACEMENT));
            assertFalse(settings.summary.getBoolean("confirmPlacement"));
            ItemStack saved = held.stack.copy();
            BlueprintTool.clear(saved);
            BlueprintTool.save(saved, data(cell(casing, 0)));
            assertFalse(BlueprintTool.confirmsPlacement(saved));
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(casing));
            assertTrue(settings.enchantItem(fixture.player, 4));
            assertSame(fixture.player.inventoryContainer, fixture.player.openContainer);
            assertSame(casing, fixture.world.getBlock(10, 64, 0));
            assertSame(Blocks.air, fixture.world.getBlock(11, 64, 0));
            assertTrue(
                ((BlueprintPlayer) fixture.player).messages.stream()
                    .anyMatch(
                        message -> message instanceof net.minecraft.util.ChatComponentTranslation translated
                            && translated.getKey()
                                .equals("factoryautomation.blueprint.missing_item")));
        }
    }

    @Test
    public void undoRestoresReplacedInventoryAndExchangesMaterialsExactlyOnce() throws Exception {
        Fixture fixture = new Fixture(true);
        BlockPos p = new BlockPos(10, 64, 0);
        fixture.world.setBlock(p.x, p.y, p.z, chest, 0, 2);
        ItemStack contents = ToolBagTestItems.ordinary(7);
        ((TileEntityChest) fixture.world.getTileEntity(p.x, p.y, p.z)).setInventorySlotContents(2, contents.copy());
        try (RemovalTool held = new RemovalTool(fixture)) {
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(casing));
            BlueprintPlacement.execute(fixture.player, new BlueprintPlan(fixture.player, data(cell(casing, 0)), p, 0));
            assertEquals(7, count(fixture.player, contents.getItem()));
            assertTrue(BlueprintUndo.execute(fixture.player));
            assertSame(chest, fixture.world.getBlock(p.x, p.y, p.z));
            assertEquals(7, ((TileEntityChest) fixture.world.getTileEntity(p.x, p.y, p.z)).getStackInSlot(2).stackSize);
            assertEquals(0, count(fixture.player, contents.getItem()));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(chest)));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(casing)));
            assertFalse(BlueprintUndo.execute(fixture.player));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(casing)));
        }
    }

    @Test
    public void undoRejectsCurrentWorkButAllowsRetryAfterStoppingAndReturnsActualOutputs() throws Exception {
        Fixture fixture = new Fixture(true);
        BlockPos p = new BlockPos(10, 64, 0), source = new BlockPos(30, 64, 0);
        fixture.world.setBlock(source.x, source.y, source.z, workingChest, 0, 2);
        ItemStack input = ToolBagTestItems.ordinary(8), output = ToolBagTestItems.ordinary(3);
        output.setItemDamage(input.getItemDamage() + 1);
        ((TileEntityChest) fixture.world.getTileEntity(source.x, source.y, source.z))
            .setInventorySlotContents(0, input.copy());
        BlueprintData blueprint = BlueprintCapture.region(fixture.player, source, source);
        try (RemovalTool held = new RemovalTool(fixture)) {
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(workingChest));
            fixture.player.inventory.setInventorySlotContents(2, input.copy());
            BlueprintPlacement.execute(fixture.player, new BlueprintPlan(fixture.player, blueprint, p, 0));
            WorkingChest machine = (WorkingChest) fixture.world.getTileEntity(p.x, p.y, p.z);
            machine.active = true;
            assertFalse(BlueprintUndo.execute(fixture.player));
            assertSame(machine, fixture.world.getTileEntity(p.x, p.y, p.z));
            machine.active = false;
            machine.progress = 5;
            assertFalse(BlueprintUndo.execute(fixture.player));
            machine.progress = 0;
            machine.setInventorySlotContents(0, null);
            machine.setInventorySlotContents(1, output.copy());
            assertTrue(BlueprintUndo.execute(fixture.player));
            assertSame(Blocks.air, fixture.world.getBlock(p.x, p.y, p.z));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(workingChest)));
            assertEquals(3, count(fixture.player, output.getItem()));
            ItemStack refunded = null;
            for (ItemStack item : fixture.player.inventory.mainInventory)
                if (item != null && item.getItem() == output.getItem()) refunded = item;
            assertNotNull(refunded);
            assertEquals(output.getItemDamage(), refunded.getItemDamage());
        }
    }

    @Test
    public void undoOnlyKeepsLatestBuildAndRequiresHoldingTool() throws Exception {
        Fixture fixture = new Fixture(true);
        fixture.player.capabilities.isCreativeMode = true;
        try (RemovalTool held = new RemovalTool(fixture)) {
            BlueprintPlacement.execute(
                fixture.player,
                new BlueprintPlan(fixture.player, data(cell(casing, 0)), new BlockPos(10, 64, 0), 0));
            BlueprintPlacement.execute(
                fixture.player,
                new BlueprintPlan(fixture.player, data(cell(other, 0)), new BlockPos(20, 64, 0), 0));
            fixture.player.inventory.currentItem = 1;
            assertFalse(BlueprintUndo.execute(fixture.player));
            fixture.player.inventory.currentItem = 0;
            assertTrue(BlueprintUndo.execute(fixture.player));
            assertSame(casing, fixture.world.getBlock(10, 64, 0));
            assertSame(Blocks.air, fixture.world.getBlock(20, 64, 0));
            assertFalse(BlueprintUndo.execute(fixture.player));
        }
    }

    @Test
    public void undoRejectsMissingReturnsAndProtectionWithoutLosingTheJournal() throws Exception {
        Fixture fixture = new Fixture(true);
        BlockPos p = new BlockPos(10, 64, 0);
        fixture.world.setBlock(p.x, p.y, p.z, other, 0, 2);
        try (RemovalTool held = new RemovalTool(fixture)) {
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(casing));
            BlueprintPlacement.execute(fixture.player, new BlueprintPlan(fixture.player, data(cell(casing, 0)), p, 0));
            for (int i = 1; i < fixture.player.inventory.mainInventory.length; i++)
                fixture.player.inventory.setInventorySlotContents(i, null);
            assertFalse(BlueprintUndo.execute(fixture.player));
            assertSame(casing, fixture.world.getBlock(p.x, p.y, p.z));
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(other));
            fixture.world.denied = p;
            assertFalse(BlueprintUndo.execute(fixture.player));
            fixture.world.denied = null;
            assertTrue(BlueprintUndo.execute(fixture.player));
            assertSame(other, fixture.world.getBlock(p.x, p.y, p.z));
        }
    }

    @Test
    public void undoRestorationFailureRollsForwardAndReturnsReclaimedMaterials() throws Exception {
        Fixture fixture = new Fixture(true);
        BlockPos p = new BlockPos(10, 64, 0);
        fixture.world.setBlock(p.x, p.y, p.z, other, 0, 2);
        try (RemovalTool held = new RemovalTool(fixture)) {
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(casing));
            BlueprintPlacement.execute(fixture.player, new BlueprintPlan(fixture.player, data(cell(casing, 0)), p, 0));
            fixture.world.fail = p;
            fixture.world.failBlock = other;
            assertFalse(BlueprintUndo.execute(fixture.player));
            assertSame(casing, fixture.world.getBlock(p.x, p.y, p.z));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(other)));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(casing)));
            assertFalse(fixture.world.captureBlockSnapshots);
        }
    }

    @Test
    public void undoPartialBuildOnlyRestoresAndRefundsThePositionsActuallyBuilt() throws Exception {
        Fixture fixture = new Fixture(true);
        BlockPos p = new BlockPos(10, 64, 0);
        fixture.world.setBlock(p.x + 1, p.y, p.z, other, 0, 2);
        try (RemovalTool held = new RemovalTool(fixture)) {
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(casing));
            BlueprintPlacement.Result placed = BlueprintPlacement.execute(
                fixture.player,
                new BlueprintPlan(fixture.player, data(cell(casing, 0), cell(casing, 1)), p, 0));
            assertFalse(placed.complete);
            assertEquals(1, placed.placed);
            assertTrue(BlueprintUndo.execute(fixture.player));
            assertSame(Blocks.air, fixture.world.getBlock(p.x, p.y, p.z));
            assertSame(other, fixture.world.getBlock(p.x + 1, p.y, p.z));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(casing)));
            assertEquals(0, count(fixture.player, Item.getItemFromBlock(other)));
        }
    }

    @Test
    public void undoDoesNotRefundItemsAlreadyExportedDuringPlacementNeighborNotification() throws Exception {
        Fixture fixture = new Fixture(true);
        BlockPos p = new BlockPos(10, 64, 0), source = new BlockPos(30, 64, 0);
        fixture.world.setBlock(source.x, source.y, source.z, chest, 0, 2);
        ItemStack input = ToolBagTestItems.ordinary(8);
        ((TileEntityChest) fixture.world.getTileEntity(source.x, source.y, source.z))
            .setInventorySlotContents(0, input.copy());
        BlueprintData blueprint = BlueprintCapture.region(fixture.player, source, source);
        try (RemovalTool held = new RemovalTool(fixture)) {
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(chest));
            fixture.player.inventory.setInventorySlotContents(2, input.copy());
            fixture.world.afterNotify = () -> {
                TileEntityChest target = (TileEntityChest) fixture.world.getTileEntity(p.x, p.y, p.z);
                if (target != null && target.getStackInSlot(0) != null) {
                    fixture.player.inventory.addItemStackToInventory(
                        target.getStackInSlot(0)
                            .copy());
                    target.setInventorySlotContents(0, null);
                }
            };
            BlueprintPlacement.execute(fixture.player, new BlueprintPlan(fixture.player, blueprint, p, 0));
            assertEquals(8, count(fixture.player, input.getItem()));
            assertTrue(BlueprintUndo.execute(fixture.player));
            assertEquals(8, count(fixture.player, input.getItem()));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(chest)));
            assertSame(Blocks.air, fixture.world.getBlock(p.x, p.y, p.z));
        }
    }

    @Test
    public void undoLeavesNewFluidIntactAndAllowsRetryAfterDrainingIt() throws Exception {
        Fixture fixture = new Fixture(true);
        BlockPos p = new BlockPos(10, 64, 0);
        try (RemovalTool held = new RemovalTool(fixture)) {
            fixture.player.inventory.setInventorySlotContents(1, new ItemStack(workingChest));
            BlueprintPlacement
                .execute(fixture.player, new BlueprintPlan(fixture.player, data(cell(workingChest, 0)), p, 0));
            WorkingChest machine = (WorkingChest) fixture.world.getTileEntity(p.x, p.y, p.z);
            machine.fluid = 1000;
            assertFalse(BlueprintUndo.execute(fixture.player));
            assertSame(machine, fixture.world.getTileEntity(p.x, p.y, p.z));
            assertEquals(1000, machine.fluid);
            machine.fluid = 0;
            assertTrue(BlueprintUndo.execute(fixture.player));
            assertEquals(1, count(fixture.player, Item.getItemFromBlock(workingChest)));
        }
    }

    private static BlueprintPlan removal(Fixture fixture, BlueprintData data, BlockPos origin,
        BlueprintOperation operation) {
        return new BlueprintPlan(
            fixture.player,
            data,
            origin,
            0,
            new BlueprintSelection(fixture.world, data, origin, 0, true),
            operation);
    }

    private static final class RemovalTool implements AutoCloseable {

        private final MachineBlueprintItem previous;
        final ItemStack stack;

        RemovalTool(Fixture fixture) {
            previous = FactoryAutomation.blueprintTool;
            FactoryAutomation.blueprintTool = new MachineBlueprintItem();
            stack = new ItemStack(FactoryAutomation.blueprintTool);
            fixture.player.inventory.setInventorySlotContents(0, stack);
            fixture.player.inventory.currentItem = 0;
        }

        @Override
        public void close() {
            FactoryAutomation.blueprintTool = previous;
        }
    }

    private static BlueprintData.Cell cell(Block block, int x) {
        return cell(block, new BlockPos(x, 0, 0));
    }

    private static BlueprintData.Cell cell(Block block, BlockPos relative) {
        return new BlueprintData.Cell(
            relative,
            Block.blockRegistry.getNameForObject(block),
            0,
            new ItemStack(Item.getItemFromBlock(block)),
            new NBTTagCompound());
    }

    private static <T extends Block> T register(String name, T block, int id) throws Exception {
        for (Object[] entry : new Object[][] { { Block.blockRegistry, block },
            { Item.itemRegistry, new ItemBlock(block) } }) {
            Method method = entry[0].getClass()
                .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            method.setAccessible(true);
            method.invoke(entry[0], id, name, entry[1]);
        }
        return block;
    }

    private static <T extends Block> T structureBlock(String name, Class<T> type, Material material) throws Exception {
        T block = allocate(type);
        field(Block.class, "blockMaterial").set(block, material);
        field(Block.class, "isTileProvider").setBoolean(block, true);
        field(Block.class, "delegate").set(
            block,
            Block.blockRegistry.getClass()
                .getMethod("getDelegate", Object.class, Class.class)
                .invoke(Block.blockRegistry, block, Block.class));
        register(name, block, nextId++);
        Method registerItem = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        registerItem.setAccessible(true);
        // The TC dev items use incompatible mappings; native tile factories and placement callbacks remain intact.
        registerItem.invoke(Item.itemRegistry, nextId - 1, name, new ItemBlock(block) {

            @Override
            public int getMetadata(int damage) {
                return damage;
            }
        }.setHasSubtypes(true));
        return block;
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field(unsafe, "theUnsafe").get(null), type));
    }

    private static void setDiamond(Item value) throws Exception {
        setStatic(Items.class, "diamond", value);
    }

    private static void setStatic(Class<?> type, String name, Object value) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Object allocator = field(unsafe, "theUnsafe").get(null);
        Field target = type.getDeclaredField(name);
        Object base = unsafe.getMethod("staticFieldBase", Field.class)
            .invoke(allocator, target);
        long offset = (Long) unsafe.getMethod("staticFieldOffset", Field.class)
            .invoke(allocator, target);
        unsafe.getMethod("putObject", Object.class, long.class, Object.class)
            .invoke(allocator, base, offset, value);
    }

    private static final class Fixture {

        final TestWorld world;
        final EntityPlayerMP player;

        Fixture() throws Exception {
            this(false);
        }

        Fixture(boolean captureGui) throws Exception {
            world = allocate(TestWorld.class);
            world.blocks = new HashMap<>();
            world.metadata = new HashMap<>();
            world.tiles = new HashMap<>();
            world.dirtyChunk = allocate(net.minecraft.world.chunk.Chunk.class);
            world.capturedBlockSnapshots = new ArrayList<>();
            field(World.class, "provider").set(world, new WorldProviderSurface());
            if (captureGui) {
                BlueprintPlayer capture = allocate(BlueprintPlayer.class);
                capture.messages = new ArrayList<>();
                capture.inventory = new net.minecraft.entity.player.InventoryPlayer(capture);
                capture.capabilities = new net.minecraft.entity.player.PlayerCapabilities();
                capture.inventoryContainer = new net.minecraft.inventory.Container() {

                    @Override
                    public boolean canInteractWith(EntityPlayer owner) {
                        return true;
                    }
                };
                capture.openContainer = capture.inventoryContainer;
                net.minecraft.entity.DataWatcher watcher = new net.minecraft.entity.DataWatcher(capture);
                watcher.addObject(0, (byte) 0);
                field(Entity.class, "dataWatcher").set(capture, watcher);
                player = capture;
            } else player = ToolBagTestItems.player();
            player.worldObj = world;
            field(Entity.class, "boundingBox")
                .set(player, AxisAlignedBB.getBoundingBox(-0.3, 64, -0.3, 0.3, 65.8, 0.3));
            player.posY = 64;
            player.eyeHeight = player.getDefaultEyeHeight();
        }
    }

    private static final class BlueprintPlayer extends EntityPlayerMP {

        java.util.List<IChatComponent> messages;

        private BlueprintPlayer() {
            super(null, null, null, null);
        }

        @Override
        public java.util.UUID getUniqueID() {
            return new java.util.UUID(0, 1);
        }

        @Override
        public void openGui(Object mod, int id, World world, int x, int y, int z) {
            openContainer = (net.minecraft.inventory.Container) new UpgradeGuiHandler()
                .getServerGuiElement(id, this, world, x, y, z);
        }

        @Override
        public void addChatMessage(IChatComponent message) {
            messages.add(message);
        }

        @Override
        public void closeScreen() {
            openContainer = inventoryContainer;
        }
    }

    private static final class CapturingHandler extends NetHandlerPlayServer {

        java.util.List<net.minecraft.network.Packet> packets;

        CapturingHandler() {
            super(null, null, null);
        }

        @Override
        public void sendPacket(net.minecraft.network.Packet packet) {
            packets.add(packet);
        }
    }

    private static final class OpenBlueprintConnection extends NetworkManager {

        OpenBlueprintConnection() {
            super(false);
        }

        @Override
        public boolean isChannelOpen() {
            return true;
        }
    }

    private static final class SilentBlueprintChannel
        extends cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper {

        SilentBlueprintChannel() {
            super("blueprint_test");
        }

        @Override
        public void sendTo(cpw.mods.fml.common.network.simpleimpl.IMessage message, EntityPlayerMP player) {}
    }

    private static final class ClientEyePlayer extends EntityPlayerMP {

        private ClientEyePlayer() {
            super(null, null, null, null);
        }

        @Override
        public float getDefaultEyeHeight() {
            return 0.12F;
        }
    }

    private static final class RunningController extends MTEEnhancedMultiBlockBase<RunningController> {

        private final IStructureDefinition<RunningController> definition;

        RunningController() {
            this(false);
        }

        RunningController(boolean includeInventory) {
            super("blueprint_running_test");
            definition = StructureDefinition.<RunningController>builder()
                .addShape("main", new String[][] { { includeInventory ? "AB" : "A" } })
                .addElement('A', StructureUtility.ofBlock(casing, 0))
                .addElement('B', StructureUtility.ofBlock(chest, 0))
                .build();
        }

        @Override
        public boolean checkStructure(boolean force, IGregTechTileEntity base) {
            // Headless tests invoke the same capture callbacks as the checkPiece mixin.
            BlueprintCapture.begin(this, "main", 0, 0, 0, null);
            BlueprintCapture.finish(this, true);
            return true;
        }

        @Override
        public IStructureDefinition<RunningController> getStructureDefinition() {
            return definition;
        }

        @Override
        public IMetaTileEntity newMetaEntity(IGregTechTileEntity base) {
            return new RunningController();
        }

        @Override
        protected MultiblockTooltipBuilder createTooltip() {
            return null;
        }

        @Override
        public ITexture[] getTexture(IGregTechTileEntity base, ForgeDirection side, ForgeDirection facing, int color,
            boolean active, boolean redstone) {
            return new ITexture[0];
        }

        @Override
        public void construct(ItemStack stack, boolean hintsOnly) {}
    }

    private static final class RunningTile extends BaseMetaTileEntity {

        boolean disableBatch;

        @Override
        public boolean privateAccess() {
            return false;
        }

        @Override
        public int getSizeInventory() {
            return 0;
        }

        @Override
        public ItemStack getCoverItemAtSide(ForgeDirection side) {
            return null;
        }

        @Override
        public ForgeDirection getFrontFacing() {
            return ForgeDirection.NORTH;
        }

        @Override
        public void writeToNBT(NBTTagCompound tag) {
            ((RunningController) getMetaTileEntity()).saveNBTData(tag);
            tag.setBoolean("batchMode", !disableBatch);
            tag.setBoolean("mLockedToSingleRecipe", true);
            tag.setLong("mStoredEnergy", 12345);
        }
    }

    /** Real TecTech parameter/NBT implementation without the quantum structure's full modpack registration. */
    private static final class NativeComputer extends tectech.thing.metaTileEntity.multi.base.TTMultiblockBase {

        NativeComputer() {
            super("blueprint_quantum_test");
        }

        @Override
        protected void parametersInstantiation_EM() {
            tectech.thing.metaTileEntity.multi.base.Parameters.Group group = parametrization.getGroup(0);
            group.makeInParameter(0, 1, null, null);
            group.makeInParameter(1, 1, null, null);
            group.makeOutParameter(0, 0, null, null);
            group.makeOutParameter(1, 0, null, null);
        }

        @Override
        public IMetaTileEntity newMetaEntity(IGregTechTileEntity base) {
            return new NativeComputer();
        }

        @Override
        public com.gtnewhorizon.structurelib.structure.IStructureDefinition<? extends tectech.thing.metaTileEntity.multi.base.TTMultiblockBase> getStructure_EM() {
            return null;
        }

        @Override
        public void construct(ItemStack stack, boolean hintsOnly) {}

        @Override
        protected MultiblockTooltipBuilder createTooltip() {
            return null;
        }

        @Override
        public ITexture[] getTexture(IGregTechTileEntity base, ForgeDirection side, ForgeDirection facing, int color,
            boolean active, boolean redstone) {
            return new ITexture[0];
        }
    }

    private static final class NativeHatch extends gregtech.api.metatileentity.implementations.MTEHatchInputBus {

        NativeHatch() {
            super("blueprint_test_hatch", 1, new String[0], new ITexture[0][][]);
        }

        @Override
        public NativeHatch newMetaEntity(IGregTechTileEntity base) {
            return new NativeHatch();
        }

        @Override
        public void initDefaultModes(NBTTagCompound itemTag) {}
    }

    private static class TestBlock extends Block {

        private final boolean inventory;

        TestBlock(Material material, boolean inventory) {
            super(material);
            this.inventory = inventory;
            setHardness(1);
        }

        @Override
        public boolean canSilkHarvest(World world, EntityPlayer player, int x, int y, int z, int meta) {
            return false;
        }

        @Override
        public int damageDropped(int meta) {
            return meta;
        }

        @Override
        public boolean hasTileEntity(int meta) {
            return inventory;
        }

        @Override
        public TileEntity createTileEntity(World world, int meta) {
            return inventory ? new TileEntityChest() : null;
        }
    }

    public static final class WorkingChest extends TileEntityChest {

        boolean active;
        int progress;
        int fluid;

        @Override
        public void writeToNBT(NBTTagCompound tag) {
            super.writeToNBT(tag);
            tag.setBoolean("mActive", active);
            tag.setInteger("mProgresstime", progress);
            if (fluid > 0) {
                NBTTagCompound tank = new NBTTagCompound();
                tank.setInteger("Amount", fluid);
                tag.setTag("mFluid", tank);
            }
        }
    }

    private static final class ExpandingChest extends TileEntityChest {

        private boolean loading;

        @Override
        public void readFromNBT(NBTTagCompound tag) {
            loading = true;
            try {
                super.readFromNBT(tag);
            } finally {
                loading = false;
            }
        }

        @Override
        public int getSizeInventory() {
            return loading || getStackInSlot(0) != null ? 6 : 3;
        }
    }

    private static final class TestWorld extends World {

        Runnable afterNotify;

        Map<BlockPos, Block> blocks;
        Map<BlockPos, Integer> metadata;
        Map<BlockPos, TileEntity> tiles;
        net.minecraft.world.chunk.Chunk dirtyChunk;
        BlockPos fail;
        BlockPos denied;
        Block failBlock;
        MovingObjectPosition ground;
        Vec3 traceStart;
        Vec3 traceEnd;

        TestWorld() {
            super(
                (ISaveHandler) null,
                "test",
                new WorldProviderSurface(),
                new WorldSettings(0, WorldSettings.GameType.SURVIVAL, false, false, WorldType.DEFAULT),
                new Profiler());
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            return blocks.getOrDefault(new BlockPos(x, y, z), Blocks.air);
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            return metadata.getOrDefault(new BlockPos(x, y, z), 0);
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return tiles.get(new BlockPos(x, y, z));
        }

        @Override
        public void removeTileEntity(int x, int y, int z) {
            tiles.remove(new BlockPos(x, y, z));
        }

        @Override
        public void setTileEntity(int x, int y, int z, TileEntity tile) {
            tile.xCoord = x;
            tile.yCoord = y;
            tile.zCoord = z;
            tile.setWorldObj(this);
            tiles.put(new BlockPos(x, y, z), tile);
        }

        @Override
        public boolean blockExists(int x, int y, int z) {
            return y >= 0 && y < 256;
        }

        @Override
        public MovingObjectPosition func_147447_a(Vec3 start, Vec3 end, boolean liquids, boolean ignoreNoBounds,
            boolean returnLastMiss) {
            traceStart = start;
            traceEnd = end;
            return ground;
        }

        @Override
        public int getHeight() {
            return 256;
        }

        @Override
        public net.minecraft.world.chunk.Chunk getChunkFromChunkCoords(int x, int z) {
            return dirtyChunk;
        }

        @Override
        public boolean canMineBlock(EntityPlayer player, int x, int y, int z) {
            return !new BlockPos(x, y, z).equals(denied);
        }

        @Override
        public boolean setBlock(int x, int y, int z, Block block, int meta, int flags) {
            BlockPos p = new BlockPos(x, y, z);
            if (p.equals(fail) && block == failBlock) return false;
            blocks.put(p, block);
            metadata.put(p, meta);
            TileEntity tile = block.createTileEntity(this, meta);
            if (tile != null) setTileEntity(x, y, z, tile);
            return true;
        }

        @Override
        public boolean setBlockMetadataWithNotify(int x, int y, int z, int meta, int flags) {
            metadata.put(new BlockPos(x, y, z), meta);
            return true;
        }

        @Override
        public void markBlockForUpdate(int x, int y, int z) {}

        @Override
        public void func_147453_f(int x, int y, int z, Block block) {}

        @Override
        public void notifyBlocksOfNeighborChange(int x, int y, int z, Block block) {
            if (afterNotify != null) afterNotify.run();
        }

        @Override
        public void markTileEntityChunkModified(int x, int y, int z, TileEntity tile) {}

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
}
