package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import com.google.common.collect.ImmutableSet;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.core.AEConfig;
import appeng.core.features.AEFeature;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.util.inv.MEInventoryCrafting;
import cpw.mods.fml.common.Loader;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.item.MachineBlueprintItem;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class BlueprintBatchPatternTest {

    private static Item previousPaper;
    private static Loader previousLoader;
    private static AEConfig previousConfig;
    private static cpw.mods.fml.relauncher.Side previousSide;
    private static MachineBlueprintItem previousTool;
    private static Object previousSidedHandler;
    private static String previousThreadName;
    private static final Map<Field, Object> seeded = new LinkedHashMap<>();

    @BeforeClass
    public static void setup() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
        previousThreadName = Thread.currentThread()
            .getName();
        Thread.currentThread()
            .setName("Server thread");
        previousSide = (cpw.mods.fml.relauncher.Side) field(cpw.mods.fml.relauncher.FMLRelaunchLog.class, "side")
            .get(null);
        field(cpw.mods.fml.relauncher.FMLRelaunchLog.class, "side").set(null, cpw.mods.fml.relauncher.Side.SERVER);
        Field loaderField = field(Loader.class, "instance");
        previousLoader = (Loader) loaderField.get(null);
        if (previousLoader == null) {
            Loader loader = allocate(Loader.class);
            field(Loader.class, "namedMods").set(loader, Collections.emptyMap());
            cpw.mods.fml.common.LoadController controller = allocate(cpw.mods.fml.common.LoadController.class);
            cpw.mods.fml.common.ModMetadata metadata = new cpw.mods.fml.common.ModMetadata();
            metadata.modId = "blueprint_test";
            metadata.name = "Blueprint test";
            cpw.mods.fml.common.DummyModContainer container = new cpw.mods.fml.common.DummyModContainer(metadata);
            field(cpw.mods.fml.common.LoadController.class, "activeContainer").set(controller, container);
            field(cpw.mods.fml.common.LoadController.class, "activeModList").set(controller, Collections.emptyList());
            field(Loader.class, "modController").set(loader, controller);
            loaderField.set(null, loader);
        }
        previousConfig = AEConfig.instance;
        if (previousConfig == null) {
            AEConfig config = allocate(AEConfig.class);
            field(AEConfig.class, "featureFlags").set(config, java.util.EnumSet.noneOf(AEFeature.class));
            config.grinderOres = new String[0];
            config.maxCraftingSteps = 100000;
            config.maxCraftingTreeVisualizationSize = 1024 * 1024;
            AEConfig.instance = config;
        }
        cpw.mods.fml.common.FMLCommonHandler common = cpw.mods.fml.common.FMLCommonHandler.instance();
        Field sidedHandler = field(cpw.mods.fml.common.FMLCommonHandler.class, "sidedDelegate");
        previousSidedHandler = sidedHandler.get(common);
        sidedHandler.set(
            common,
            Proxy.newProxyInstance(
                getLoader(),
                new Class<?>[] { cpw.mods.fml.common.IFMLSidedHandler.class },
                (proxy, method, args) -> method.getName()
                    .equals("getSide") ? cpw.mods.fml.relauncher.Side.SERVER : null));
        previousPaper = Items.paper;
        if (Items.paper == null) setPaper(ToolBagTestItems.register(new Item()));
        Item dummy = ToolBagTestItems.register(new Item());
        Block block = new Block(Material.wood) {};
        java.lang.reflect.Method add = Block.blockRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        add.setAccessible(true);
        add.invoke(Block.blockRegistry, 3899, "blueprint_test:ae_bootstrap", block);
        java.lang.reflect.Method addItem = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        addItem.setAccessible(true);
        addItem.invoke(Item.itemRegistry, 3899, "blueprint_test:ae_bootstrap", new ItemBlock(block));
        for (Class<?> vanilla : new Class<?>[] { Items.class, Blocks.class })
            for (Field target : vanilla.getDeclaredFields()) {
                if ((Item.class.isAssignableFrom(target.getType()) || Block.class.isAssignableFrom(target.getType()))
                    && target.get(null) == null) {
                    seeded.put(target, null);
                    setStatic(target, Item.class.isAssignableFrom(target.getType()) ? dummy : block);
                }
            }
        previousTool = FactoryAutomation.blueprintTool;
        FactoryAutomation.blueprintTool = ToolBagTestItems.register(new MachineBlueprintItem());
        appeng.api.AEApi.instance()
            .storage();
        appeng.api.storage.data.AEStackTypeRegistry.initNetworkIds();
    }

    @AfterClass
    public static void cleanup() throws Exception {
        Thread.currentThread()
            .setName(previousThreadName);
        setPaper(previousPaper);
        field(Loader.class, "instance").set(null, previousLoader);
        AEConfig.instance = previousConfig;
        field(cpw.mods.fml.relauncher.FMLRelaunchLog.class, "side").set(null, previousSide);
        FactoryAutomation.blueprintTool = previousTool;
        field(cpw.mods.fml.common.FMLCommonHandler.class, "sidedDelegate")
            .set(cpw.mods.fml.common.FMLCommonHandler.instance(), previousSidedHandler);
        for (Map.Entry<Field, Object> entry : seeded.entrySet()) setStatic(entry.getKey(), entry.getValue());
    }

    @Test
    public void emptyFourKCellsMatchFreshStockAfterNativeInspectionAndCanonicalizeOlderBlueprints() throws Exception {
        appeng.items.storage.ItemBasicStorageCell cell = fourKCell();
        ItemStack fresh = new ItemStack(cell), inspected = fresh.copy();
        new appeng.me.storage.ItemCellInventory(inspected, null);
        assertNotNull(inspected.getTagCompound());
        assertFalse(ItemStack.areItemStackTagsEqual(fresh, inspected));
        assertTrue(BlueprintState.matches(fresh, inspected));
        assertTrue(BlueprintState.matches(inspected, fresh));
        cell.getUpgradesInventory(inspected)
            .markDirty();
        cell.getConfigAEInventory(inspected)
            .markDirty();
        if (!inspected.hasTagCompound()) inspected.setTagCompound(new NBTTagCompound());
        inspected.getTagCompound()
            .setShort("it", (short) 0);
        inspected.getTagCompound()
            .setLong("ic", 0);
        inspected.getTagCompound()
            .setString("FuzzyMode", "IGNORE_ALL");
        assertNull(
            BlueprintState.readItem(BlueprintState.writeItem(inspected))
                .getTagCompound());
        BlueprintBill bill = new BlueprintBill();
        bill.add(inspected, 1);
        bill.query(
            (predicate, simulate, count) -> predicate.test(fresh) ? Collections.singletonMap(fresh, 1)
                : Collections.emptyMap(),
            false);
        assertTrue(bill.sufficient());
        assertNull(bill.entries.get(0).item.getTagCompound());
        assertNotNull(inspected.getTagCompound());
    }

    @Test
    public void wirelessMeOutputBusRestoresFourKCellAfterNativeSlotCallbackInitializesItsNbt() throws Exception {
        dev.gtnh.factoryautomation.ae.wireless.WirelessOutputBus bus = wirelessOutputBus();
        ItemStack cell = new ItemStack(fourKCell());
        NBTTagCompound settings = cellSettings(cell);

        BlueprintState.restoreContentsFor(bus, settings);

        ItemStack installed = bus.getStackInSlot(0);
        assertEquals(1, installed.stackSize);
        assertTrue(BlueprintState.matches(cell, installed));
        assertFalse(ItemStack.areItemStackTagsEqual(cell, installed));
        assertNull(cell.getTagCompound());
        assertTrue(restoredInventory(settings, BlueprintState.inventoriesFor(bus)));
    }

    @Test
    public void olderBlueprintWithInitializedEmptyCellPassesFinalInventoryVerification() throws Exception {
        dev.gtnh.factoryautomation.ae.wireless.WirelessOutputBus bus = wirelessOutputBus();
        ItemStack cell = new ItemStack(fourKCell());
        new appeng.me.storage.ItemCellInventory(cell, null);
        cell.getTagCompound()
            .setShort("it", (short) 0);
        cell.getTagCompound()
            .setLong("ic", 0);
        NBTTagCompound settings = cellSettings(cell);
        NBTTagCompound slot = settings.getTagList("inventories", 10)
            .getCompoundTagAt(0)
            .getTagList("slots", 10)
            .getCompoundTagAt(0);
        // Before canonicalization was introduced, stored blueprints retained AE's empty bookkeeping tags.
        slot.setTag("item", cell.writeToNBT(new NBTTagCompound()));
        NBTTagCompound original = (NBTTagCompound) settings.copy();

        BlueprintState.restoreContentsFor(bus, settings);

        assertTrue(restoredInventory(settings, BlueprintState.inventoriesFor(bus)));
        assertEquals(original, settings);
    }

    @Test
    public void nativeMeOutputCellRestorePreservesPartitionsContentsAndNameAndRejectsLostPhysicalState()
        throws Exception {
        dev.gtnh.factoryautomation.ae.wireless.WirelessOutputBus bus = wirelessOutputBus();
        appeng.items.storage.ItemBasicStorageCell cellItem = fourKCell();
        ItemStack cell = new ItemStack(cellItem).setStackDisplayName("农场产物");
        cellItem.getConfigAEInventory(cell)
            .putAEStackInSlot(0, appeng.util.item.AEItemStack.create(ToolBagTestItems.ordinary(1)));
        cellItem.getConfigAEInventory(cell)
            .markDirty();
        new appeng.me.storage.ItemCellInventory(cell, null).injectItems(
            appeng.util.item.AEItemStack.create(ToolBagTestItems.ordinary(3)),
            appeng.api.config.Actionable.MODULATE,
            null);
        NBTTagCompound settings = cellSettings(cell);
        BlueprintState.restoreContentsFor(bus, settings);
        assertTrue(BlueprintState.matches(cell, bus.getStackInSlot(0)));
        assertTrue(restoredInventory(settings, BlueprintState.inventoriesFor(bus)));

        for (ItemStack rejected : new ItemStack[] { new ItemStack(cellItem), cell.copy()
            .setStackDisplayName("不同名称"), new ItemStack(cellItem, 2) }) {
            net.minecraft.inventory.InventoryBasic inventory = new net.minecraft.inventory.InventoryBasic(
                "main",
                true,
                1) {

                @Override
                public void setInventorySlotContents(int index, ItemStack stack) {
                    super.setInventorySlotContents(index, rejected.copy());
                }
            };
            assertThrows(IllegalArgumentException.class, () -> BlueprintState.restoreContentsFor(inventory, settings));
        }
        NBTTagCompound differentCount = cellSettings(new ItemStack(cellItem, 2));
        assertFalse(
            restoredInventory(cellSettings(new ItemStack(cellItem)), differentCount.getTagList("inventories", 10)));
    }

    private static dev.gtnh.factoryautomation.ae.wireless.WirelessOutputBus wirelessOutputBus() throws Exception {
        java.lang.reflect.Constructor<dev.gtnh.factoryautomation.ae.wireless.WirelessOutputBus> constructor = dev.gtnh.factoryautomation.ae.wireless.WirelessOutputBus.class
            .getDeclaredConstructor(
                String.class,
                int.class,
                String[].class,
                gregtech.api.interfaces.ITexture[][][].class);
        constructor.setAccessible(true);
        return constructor.newInstance(
            "blueprint_test_wireless_output",
            4,
            new String[0],
            new gregtech.api.interfaces.ITexture[0][][]);
    }

    private static boolean restoredInventory(NBTTagCompound expected, net.minecraft.nbt.NBTTagList inventories) {
        NBTTagCompound actual = (NBTTagCompound) expected.copy();
        actual.setTag("inventories", inventories);
        return BlueprintState.restored(
            new BlueprintData.Cell(
                new dev.gtnh.factoryautomation.upgrade.BlockPos(0, 0, 0),
                "test:bus",
                0,
                null,
                expected),
            new BlueprintData.Cell(
                new dev.gtnh.factoryautomation.upgrade.BlockPos(0, 0, 0),
                "test:bus",
                0,
                null,
                actual));
    }

    private static NBTTagCompound cellSettings(ItemStack cell) {
        NBTTagCompound settings = new NBTTagCompound();
        net.minecraft.nbt.NBTTagList groups = new net.minecraft.nbt.NBTTagList();
        NBTTagCompound group = new NBTTagCompound();
        group.setString("name", "main");
        net.minecraft.nbt.NBTTagList slots = new net.minecraft.nbt.NBTTagList();
        NBTTagCompound slot = new NBTTagCompound();
        slot.setInteger("slot", 0);
        slot.setTag("item", BlueprintState.writeItem(cell));
        slots.appendTag(slot);
        group.setTag("slots", slots);
        groups.appendTag(group);
        settings.setTag("inventories", groups);
        return settings;
    }

    @Test
    public void cellContentsPartitionsUpgradesAndNamesRemainExactRequirements() throws Exception {
        appeng.items.storage.ItemBasicStorageCell cell = fourKCell();
        ItemStack fresh = new ItemStack(cell);
        ItemStack stored = fresh.copy();
        new appeng.me.storage.ItemCellInventory(stored, null).injectItems(
            appeng.util.item.AEItemStack.create(ToolBagTestItems.ordinary(3)),
            appeng.api.config.Actionable.MODULATE,
            null);
        assertFalse(BlueprintState.matches(fresh, stored));
        ItemStack partitioned = fresh.copy();
        cell.getConfigAEInventory(partitioned)
            .putAEStackInSlot(0, appeng.util.item.AEItemStack.create(ToolBagTestItems.ordinary(1)));
        cell.getConfigAEInventory(partitioned)
            .markDirty();
        assertFalse(BlueprintState.matches(fresh, partitioned));
        ItemStack upgraded = fresh.copy();
        upgraded.setTagCompound(new NBTTagCompound());
        NBTTagCompound upgrades = new NBTTagCompound();
        upgrades.setTag(
            "#0",
            ToolBagTestItems.ordinary(1)
                .writeToNBT(new NBTTagCompound()));
        upgraded.getTagCompound()
            .setTag("upgrades", upgrades);
        assertFalse(BlueprintState.matches(fresh, upgraded));
        ItemStack named = fresh.copy()
            .setStackDisplayName("农场存储");
        assertFalse(BlueprintState.matches(fresh, named));
        assertTrue(BlueprintState.matches(stored, BlueprintState.readItem(BlueprintState.writeItem(stored))));
        assertTrue(BlueprintState.matches(partitioned, BlueprintState.readItem(BlueprintState.writeItem(partitioned))));
        ItemStack pattern = ToolBagTestItems.ordinary(1), differentPattern = pattern.copy();
        pattern.setTagCompound(new NBTTagCompound());
        differentPattern.setTagCompound(new NBTTagCompound());
        pattern.getTagCompound()
            .setInteger("ic", 1);
        differentPattern.getTagCompound()
            .setInteger("ic", 0);
        assertFalse(BlueprintState.matches(pattern, differentPattern));
    }

    private static appeng.items.storage.ItemBasicStorageCell fourKCell() throws Exception {
        // Skip global material/entity registration, keeping the native cell and native inventory implementation.
        appeng.items.storage.ItemBasicStorageCell cell = allocate(appeng.items.storage.ItemBasicStorageCell.class);
        field(Item.class, "delegate").set(
            cell,
            Item.itemRegistry.getClass()
                .getMethod("getDelegate", Object.class, Class.class)
                .invoke(Item.itemRegistry, cell, Item.class));
        field(appeng.items.AEBaseCell.class, "totalBytes").setLong(cell, 4096);
        field(appeng.items.AEBaseCell.class, "totalTypes").setInt(cell, 63);
        field(appeng.items.AEBaseCell.class, "perType").setInt(cell, 32);
        cell.setMaxStackSize(1);
        return ToolBagTestItems.register(cell);
    }

    @Test
    public void patternSurvivesNativeCpuItemSerializationIncludingLargeCountsAndExactNbt() {
        ItemStack first = ToolBagTestItems.ordinary(5000), second = ToolBagTestItems.ordinary(1);
        second.setTagCompound(new NBTTagCompound());
        second.getTagCompound()
            .setString("configuration", "中文样板");
        BlueprintBatchPattern pattern = new BlueprintBatchPattern("机器", Arrays.asList(first, second));
        ItemStack saved = ItemStack.loadItemStackFromNBT(
            pattern.getPattern()
                .writeToNBT(new NBTTagCompound()));
        BlueprintBatchPattern restored = (BlueprintBatchPattern) FactoryAutomation.blueprintTool
            .getPatternForItem(saved, null);
        assertEquals(pattern, restored);
        assertEquals(5000, restored.getInputs()[0].getStackSize());
        assertTrue(BlueprintState.matches(second, restored.getInputs()[1].getItemStack()));
        assertEquals(1, restored.getOutputs().length);
        assertTrue(BlueprintBatchPattern.isReceipt(restored.getOutputs()[0]));
        assertTrue(
            restored.getOutputs()[0].getItemStack()
                .getDisplayName()
                .contains("机器"));
        assertNull(
            FactoryAutomation.blueprintTool.getPatternForItem(new ItemStack(FactoryAutomation.blueprintTool), null));
    }

    @Test
    public void preparationMediumReturnsAllPhysicalInputsToTheOwningCpuAndProducesNoPaper() throws Exception {
        BlueprintBatchPattern pattern = new BlueprintBatchPattern(
            "机器",
            Arrays.asList(ToolBagTestItems.ordinary(22), ToolBagTestItems.ordinary(3)));
        Cpu cpu = allocate(Cpu.class);
        cpu.output = pattern.getOutputs()[0];
        cpu.returned = new ArrayList<>();
        ICraftingGrid crafting = (ICraftingGrid) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { ICraftingGrid.class },
            (proxy, method, args) -> method.getName()
                .equals("getCpus") ? ImmutableSet.<ICraftingCPU>of(cpu) : null);
        IGrid grid = (IGrid) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IGrid.class },
            (proxy, method, args) -> crafting);
        MEInventoryCrafting materials = new MEInventoryCrafting(new appeng.container.ContainerNull(), 2, 1);
        materials.setInventorySlotContents(0, pattern.getInputs()[0].copy());
        materials.setInventorySlotContents(1, pattern.getInputs()[1].copy());
        assertTrue(
            pattern.mediums(grid)
                .get(0)
                .pushPattern(pattern, materials));
        assertEquals(2, cpu.returned.size());
        assertEquals(
            22,
            cpu.returned.get(0)
                .getStackSize());
        assertEquals(
            3,
            cpu.returned.get(1)
                .getStackSize());
        for (IAEStack<?> item : cpu.returned) assertFalse(BlueprintBatchPattern.isReceipt(item));
        cpu.output = new BlueprintBatchPattern("另一任务", Collections.singletonList(ToolBagTestItems.ordinary(1)))
            .getOutputs()[0];
        assertFalse(
            pattern.mediums(grid)
                .get(0)
                .pushPattern(pattern, materials));
        assertEquals(2, cpu.returned.size());
    }

    @Test
    public void nativeCalculatorCombinesEveryShortageAndReservesExistingFinalMaterials() throws Exception {
        ItemStack raw = ToolBagTestItems.ordinary(16);
        ItemStack first = ToolBagTestItems.ordinary(22), second = ToolBagTestItems.ordinary(3);
        appeng.util.item.ItemList stock = new appeng.util.item.ItemList();
        stock.add(appeng.util.item.AEItemStack.create(raw));
        ItemStack existing = first.copy();
        existing.stackSize = 50;
        stock.add(appeng.util.item.AEItemStack.create(existing));
        appeng.api.storage.IMEMonitor<?> monitor = (appeng.api.storage.IMEMonitor<?>) Proxy.newProxyInstance(
            getLoader(),
            new Class<?>[] { appeng.api.storage.IMEMonitor.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("getAvailableItems")) {
                    appeng.api.storage.data.IItemList list = (appeng.api.storage.data.IItemList) args[0];
                    for (appeng.api.storage.data.IAEItemStack item : stock) list.addStorage(item);
                    return list;
                }
                if (method.getName()
                    .equals("getStorageList")) return stock;
                throw new AssertionError(method.toString());
            });
        appeng.api.storage.IMEMonitor<?> emptyMonitor = (appeng.api.storage.IMEMonitor<?>) Proxy.newProxyInstance(
            getLoader(),
            new Class<?>[] { appeng.api.storage.IMEMonitor.class },
            (proxy, method, args) -> method.getName()
                .equals("getStorageList") ? new appeng.util.item.FluidList() : null);
        appeng.api.networking.storage.IStorageGrid storage = (appeng.api.networking.storage.IStorageGrid) Proxy
            .newProxyInstance(
                getLoader(),
                new Class<?>[] { appeng.api.networking.storage.IStorageGrid.class },
                (proxy, method, args) -> method.getName()
                    .equals("getItemInventory")
                    || args != null && args.length == 1
                        && args[0] == appeng.util.item.AEItemStack.create(raw)
                            .getStackType() ? monitor : emptyMonitor);
        appeng.api.networking.crafting.ICraftingPatternDetails recipeA = recipe(raw, first, 2);
        appeng.api.networking.crafting.ICraftingPatternDetails recipeB = recipe(raw, second, 1);
        com.google.common.collect.ImmutableMap<IAEStack<?>, com.google.common.collect.ImmutableList<appeng.api.networking.crafting.ICraftingPatternDetails>> patterns = com.google.common.collect.ImmutableMap
            .of(
                recipeA.getOutputs()[0],
                com.google.common.collect.ImmutableList.of(recipeA),
                recipeB.getOutputs()[0],
                com.google.common.collect.ImmutableList.of(recipeB));
        ICraftingGrid crafting = (ICraftingGrid) Proxy
            .newProxyInstance(getLoader(), new Class<?>[] { ICraftingGrid.class }, (proxy, method, args) -> {
                if (method.getName()
                    .equals("getCraftingMultiPatterns")) return patterns;
                if (method.getName()
                    .equals("canEmitFor")) return false;
                throw new AssertionError(method.toString());
            });
        IGrid grid = (IGrid) Proxy.newProxyInstance(
            getLoader(),
            new Class<?>[] { IGrid.class },
            (proxy, method, args) -> args[0] == ICraftingGrid.class ? crafting : storage);
        appeng.crafting.v2.CraftingJobV2<IAEItemStack> job = BlueprintCraftingJob.create(
            allocate(net.minecraft.world.WorldServer.class),
            grid,
            new appeng.api.networking.security.BaseActionSource() {},
            new BlueprintBatchPattern("机器", Arrays.asList(first, second)));
        for (int i = 0; i < 100 && !job.isDone(); i++) job.simulateFor(10);
        assertTrue(
            job.getErrorMessage(),
            job.getErrorMessage()
                .isEmpty());
        assertTrue(job.isDone());
        assertEquals(appeng.crafting.v2.CraftingJobV2.class, job.getClass());
        appeng.crafting.v2.CraftingTreeSerializer serializer = new appeng.crafting.v2.CraftingTreeSerializer(
            job.getContext().world);
        serializer.writeSerializableAndQueueChildren(job);
        assertTrue(
            serializer.finalizeSerializer()
                .readableBytes() > 0);
        assertFalse(job.isSimulation());
        appeng.api.storage.data.IItemList<IAEStack<?>> plan = appeng.api.AEApi.instance()
            .storage()
            .createAEStackList();
        job.populatePlan(plan);
        IAEStack<?> plannedRaw = plan.findPrecise(appeng.util.item.AEItemStack.create(raw));
        assertNotNull(plannedRaw);
        assertEquals(14, plannedRaw.getStackSize()); // 11 batches of A + 3 batches of B share the same raw stock.
        assertEquals(
            22,
            plan.findPrecise(appeng.util.item.AEItemStack.create(first))
                .getCountRequestable());
        assertEquals(
            3,
            plan.findPrecise(appeng.util.item.AEItemStack.create(second))
                .getCountRequestable());
        assertEquals(
            50,
            stock.findPrecise(appeng.util.item.AEItemStack.create(first))
                .getStackSize());

        // The native confirmation page computes missing quantities against getStorageAtBeginning().
        stock.findPrecise(appeng.util.item.AEItemStack.create(raw))
            .setStackSize(8);
        appeng.crafting.v2.CraftingJobV2<IAEItemStack> missingRaw = BlueprintCraftingJob.create(
            allocate(net.minecraft.world.WorldServer.class),
            grid,
            new appeng.api.networking.security.BaseActionSource() {},
            new BlueprintBatchPattern("缺原料", Arrays.asList(first, second)));
        finishCalculation(missingRaw);
        assertTrue(missingRaw.isSimulation());
        appeng.api.storage.data.IItemList<IAEStack<?>> missingPlan = appeng.api.AEApi.instance()
            .storage()
            .createAEStackList();
        missingRaw.populatePlan(missingPlan);
        IAEStack<?> requestedRaw = missingPlan.findPrecise(appeng.util.item.AEItemStack.create(raw));
        IAEStack<?> availableRaw = missingRaw.getStorageAtBeginning()
            .extractItems(requestedRaw.copy(), appeng.api.config.Actionable.SIMULATE);
        assertEquals(6, requestedRaw.getStackSize() - availableRaw.getStackSize());

        ICraftingGrid noRecipes = (ICraftingGrid) Proxy.newProxyInstance(
            getLoader(),
            new Class<?>[] { ICraftingGrid.class },
            (proxy, method, args) -> method.getName()
                .equals("canEmitFor") ? false : com.google.common.collect.ImmutableMap.of());
        IGrid missingRecipeGrid = (IGrid) Proxy.newProxyInstance(
            getLoader(),
            new Class<?>[] { IGrid.class },
            (proxy, method, args) -> args[0] == ICraftingGrid.class ? noRecipes : storage);
        appeng.crafting.v2.CraftingJobV2<IAEItemStack> missingRecipe = BlueprintCraftingJob.create(
            allocate(net.minecraft.world.WorldServer.class),
            missingRecipeGrid,
            new appeng.api.networking.security.BaseActionSource() {},
            new BlueprintBatchPattern("缺样板", Collections.singletonList(first)));
        finishCalculation(missingRecipe);
        assertTrue(missingRecipe.isSimulation());
        missingPlan = appeng.api.AEApi.instance()
            .storage()
            .createAEStackList();
        missingRecipe.populatePlan(missingPlan);
        assertEquals(
            22,
            missingPlan.findPrecise(appeng.util.item.AEItemStack.create(first))
                .getStackSize());
        assertNull(
            missingRecipe.getStorageAtBeginning()
                .extractItems(appeng.util.item.AEItemStack.create(first), appeng.api.config.Actionable.SIMULATE));
        assertEquals(
            50,
            stock.findPrecise(appeng.util.item.AEItemStack.create(first))
                .getStackSize());
    }

    private static void finishCalculation(appeng.crafting.v2.CraftingJobV2<?> job) {
        for (int i = 0; i < 100 && !job.isDone(); i++) job.simulateFor(10);
        assertTrue(job.getErrorMessage(), job.isDone());
        assertEquals("", job.getErrorMessage());
    }

    @Test
    public void nativeConfirmationSynchronizesWithTheNativeClientContainerAndCancelsOnClose() throws Exception {
        net.minecraft.entity.player.EntityPlayerMP player = ToolBagTestItems.player();
        player.inventory.setInventorySlotContents(0, new ItemStack(FactoryAutomation.blueprintTool));
        java.util.concurrent.CompletableFuture<appeng.api.networking.crafting.ICraftingJob> future = new java.util.concurrent.CompletableFuture<>();
        Class<?> portClass = Class.forName(BlueprintCrafting.class.getName() + "$NativePort");
        Object port = allocate(portClass);
        field(portClass, "output").set(port, appeng.util.item.AEItemStack.create(new ItemStack(Items.paper)));
        Class<?> openingClass = Class.forName(BlueprintCrafting.class.getName() + "$Opening");
        Object opening = allocate(openingClass);
        field(openingClass, "port").set(opening, port);
        field(openingClass, "future").set(opening, future);
        Class<?> serverClass = Class.forName(BlueprintCrafting.class.getName() + "$Confirmation");
        java.lang.reflect.Constructor<?> constructor = serverClass
            .getDeclaredConstructor(net.minecraft.entity.player.EntityPlayerMP.class, openingClass);
        constructor.setAccessible(true);
        appeng.container.implementations.ContainerCraftConfirm server = (appeng.container.implementations.ContainerCraftConfirm) constructor
            .newInstance(player, opening);
        appeng.container.implementations.ContainerCraftConfirm client = new appeng.container.implementations.ContainerCraftConfirm(
            player.inventory,
            new BlueprintCrafting.Host(player));
        assertFalse(server.isAutoStart());
        assertFalse(server.isAutoStartAndFollow());
        server.bytesUsed = 2048;
        server.simulation = true;
        server.errorMessage = "原料不足";
        io.netty.buffer.ByteBuf data = io.netty.buffer.Unpooled.buffer();
        new appeng.container.guisync.DataSynchronization(server).writeAll(data);
        new appeng.container.guisync.DataSynchronization(client)
            .readUpdate(data, new it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap<>());
        assertEquals(2048, client.bytesUsed);
        assertTrue(client.simulation);
        assertEquals("原料不足", client.errorMessage);
        assertNotNull(server.getOpenContext());
        assertNotNull(server.getPrimaryGui());
        server.onContainerClosed(player);
        assertTrue(future.isCancelled());
    }

    private static ClassLoader getLoader() {
        return BlueprintBatchPatternTest.class.getClassLoader();
    }

    private static appeng.api.networking.crafting.ICraftingPatternDetails recipe(ItemStack raw, ItemStack output,
        int produced) {
        appeng.api.storage.data.IAEItemStack[] inputs = { appeng.util.item.AEItemStack.create(raw)
            .setStackSize(1) };
        appeng.api.storage.data.IAEItemStack[] outputs = { appeng.util.item.AEItemStack.create(output)
            .setStackSize(produced) };
        ItemStack encoded = ToolBagTestItems.ordinary(1);
        return (appeng.api.networking.crafting.ICraftingPatternDetails) Proxy.newProxyInstance(
            getLoader(),
            new Class<?>[] { appeng.api.networking.crafting.ICraftingPatternDetails.class },
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getInputs":
                    case "getCondensedInputs":
                    case "getAEInputs":
                    case "getCondensedAEInputs":
                        return inputs;
                    case "getOutputs":
                    case "getCondensedOutputs":
                    case "getAEOutputs":
                    case "getCondensedAEOutputs":
                        return outputs;
                    case "hashCode":
                        return System.identityHashCode(proxy);
                    case "equals":
                        return proxy == args[0];
                    case "toString":
                        return "test recipe";
                    case "getPattern":
                        return encoded;
                    case "getPriority":
                        return 0;
                    case "getOutput":
                        return null;
                    default:
                        return false;
                }
            });
    }

    @Test
    public void nativeCpuRestoresTheOwnerAndPreparedMaterialsAfterSaving() {
        java.util.UUID owner = java.util.UUID.randomUUID();
        BlueprintBatchPattern pattern = new BlueprintBatchPattern(
            "机器",
            Collections.singletonList(ToolBagTestItems.ordinary(5000)),
            owner.toString());
        SavedCpu cpu = new SavedCpu();
        cpu.initialize(pattern.getOutputs()[0]);
        cpu.addStorage(pattern.getInputs()[0].copy());
        NBTTagCompound state = new NBTTagCompound();
        cpu.writeToNBT(state);
        SavedCpu restored = new SavedCpu();
        restored.readFromNBT(state);
        assertTrue(
            "Saved CPU receipt: " + state.getCompoundTag("finalOutput"),
            BlueprintBatchPattern.ownedBy(restored.getFinalMultiOutput(), owner));
        assertEquals(
            5000,
            restored.getInventory()
                .findPrecise(pattern.getInputs()[0])
                .getStackSize());
        assertNull(
            restored.getInventory()
                .findPrecise(pattern.getOutputs()[0]));
    }

    @Test
    public void appendedBatchesUseNativeMergeAndKeepIndependentRequirementsAfterPatternReload() {
        java.util.UUID owner = java.util.UUID.randomUUID();
        BlueprintBatchPattern first = new BlueprintBatchPattern(
            "第一台",
            Collections.singletonList(ToolBagTestItems.ordinary(5)),
            owner.toString());
        BlueprintBatchPattern second = new BlueprintBatchPattern(
            "第二台",
            Collections.singletonList(ToolBagTestItems.ordinary(17)),
            owner.toString(),
            first.getOutputs()[0]);
        assertTrue(first.getOutputs()[0].isSameType(second.getOutputs()[0]));
        assertNotEquals(first, second);
        assertEquals(first, BlueprintBatchPattern.read(first.getPattern()));
        assertThrows(
            IllegalArgumentException.class,
            () -> new BlueprintBatchPattern(
                "其他玩家",
                Collections.singletonList(ToolBagTestItems.ordinary(1)),
                java.util.UUID.randomUUID()
                    .toString(),
                first.getOutputs()[0]));
        SavedCpu cpu = new SavedCpu();
        cpu.addCrafting(first, 1);
        cpu.initialize(first.getOutputs()[0].copy());
        cpu.addCrafting(second, 1);
        cpu.append(second.getOutputs()[0].copy());
        assertEquals(2, cpu.pendingPatterns());
        assertEquals(
            2,
            cpu.getFinalMultiOutput()
                .getStackSize());
        SavedCpu restored = new SavedCpu();
        // The unit JVM lacks Forge's NBTTagList access transformer used by native CPU task serialization.
        // Round-trip persisted patterns, then feed them through the native CPU task map and output merger.
        BlueprintBatchPattern savedFirst = BlueprintBatchPattern.read(
            ItemStack.loadItemStackFromNBT(
                first.getPattern()
                    .writeToNBT(new NBTTagCompound())));
        BlueprintBatchPattern savedSecond = BlueprintBatchPattern.read(
            ItemStack.loadItemStackFromNBT(
                second.getPattern()
                    .writeToNBT(new NBTTagCompound())));
        restored.addCrafting(savedFirst, 1);
        restored.initialize(savedFirst.getOutputs()[0].copy());
        restored.addCrafting(savedSecond, 1);
        restored.append(savedSecond.getOutputs()[0].copy());
        assertEquals(2, restored.pendingPatterns());
        assertEquals(22, restored.pendingInputCount());
        assertEquals(
            2,
            restored.getFinalMultiOutput()
                .getStackSize());
        restored.finishBatch(first);
        assertEquals(
            1,
            restored.getFinalMultiOutput()
                .getStackSize());
        assertTrue(BlueprintBatchPattern.ownedBy(restored.getFinalMultiOutput(), owner));
    }

    @Test
    public void nativeConfirmationAcceptsTheBusyCpuForAnAppendedReceiptAndRejectsOtherJobs() throws Exception {
        net.minecraft.entity.player.EntityPlayerMP player = ToolBagTestItems.player();
        player.inventory.setInventorySlotContents(0, new ItemStack(FactoryAutomation.blueprintTool));
        BlueprintBatchPattern first = new BlueprintBatchPattern(
            "第一台",
            Collections.singletonList(ToolBagTestItems.ordinary(5)),
            player.getUniqueID()
                .toString());
        BlueprintBatchPattern second = new BlueprintBatchPattern(
            "第二台",
            Collections.singletonList(ToolBagTestItems.ordinary(17)),
            player.getUniqueID()
                .toString(),
            first.getOutputs()[0]);
        appeng.container.implementations.ContainerCraftConfirm screen = new appeng.container.implementations.ContainerCraftConfirm(
            player.inventory,
            new BlueprintCrafting.Host(player));
        screen.bytesUsed = 64;
        screen.setItemToCraft(second.getOutputs()[0]);
        NBTTagCompound status = new NBTTagCompound(), output = new NBTTagCompound();
        first.getOutputs()[0].writeToNBTGeneric(output);
        status.setTag("crafting", output);
        status.setBoolean("isBusy", true);
        status.setBoolean("craftingLinkStandalone", true);
        status.setLong("storage", 4096);
        status.setLong("usedStorage", 128);
        assertTrue(screen.cpuMatches(new appeng.container.implementations.CraftingCPUStatus(status)));
        status.setLong("storage", 128);
        assertFalse(screen.cpuMatches(new appeng.container.implementations.CraftingCPUStatus(status)));
        status.setLong("storage", 4096);
        status.setBoolean("craftingLinkStandalone", false);
        assertFalse(screen.cpuMatches(new appeng.container.implementations.CraftingCPUStatus(status)));
        status.setBoolean("craftingLinkStandalone", true);
        screen.setItemToCraft(
            new BlueprintBatchPattern("其他任务", Collections.singletonList(ToolBagTestItems.ordinary(2))).getOutputs()[0]);
        assertFalse(screen.cpuMatches(new appeng.container.implementations.CraftingCPUStatus(status)));
    }

    private static final class SavedCpu extends CraftingCPUCluster {

        SavedCpu() {
            super(null, null);
        }

        void initialize(appeng.api.storage.data.IAEItemStack output) {
            finalOutput.init(output);
        }

        void append(IAEItemStack output) {
            finalOutput.merge(output);
        }

        int pendingPatterns() {
            return tasks.size();
        }

        long pendingInputCount() {
            long count = 0;
            for (appeng.api.networking.crafting.ICraftingPatternDetails pattern : tasks.keySet())
                for (IAEStack<?> input : pattern.getCondensedAEInputs()) count += input.getStackSize();
            return count;
        }

        void finishBatch(BlueprintBatchPattern pattern) {
            finalOutput.performFakeCrafting(pattern);
        }

        @Override
        public net.minecraft.world.World getWorld() {
            return null;
        }
    }

    @Test
    public void fakeCraftingHookMatchesBothChecksInThePinnedAeCpu() throws Exception {
        int[] checks = { 0 };
        new ClassReader("appeng.me.cluster.implementations.CraftingCPUCluster").accept(new ClassVisitor(Opcodes.ASM5) {

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature,
                String[] exceptions) {
                if (!name.equals("executeCrafting")) return null;
                return new MethodVisitor(Opcodes.ASM5) {

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String name, String desc,
                        boolean isInterface) {
                        if (owner.equals("appeng/me/cluster/implementations/CraftingCPUCluster$finalOutput")
                            && name.equals("isFakeCrafting")
                            && desc.equals("()Z")) checks[0]++;
                    }
                };
            }
        }, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        assertEquals(2, checks[0]);
    }

    private static final class Cpu extends CraftingCPUCluster {

        IAEStack<?> output;
        List<IAEStack<?>> returned;

        Cpu() {
            super(null, null);
        }

        @Override
        public IAEStack<?> getFinalMultiOutput() {
            return output;
        }

        @Override
        public void addStorage(IAEStack<?> input) {
            returned.add(input);
        }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field instance = unsafe.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(instance.get(null), type));
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field result = type.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    private static void setPaper(Item item) throws Exception {
        setStatic(Items.class.getDeclaredField("paper"), item);
    }

    private static void setStatic(Field paper, Object item) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field instance = unsafe.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        Object allocator = instance.get(null);
        Object base = unsafe.getMethod("staticFieldBase", Field.class)
            .invoke(allocator, paper);
        long offset = (Long) unsafe.getMethod("staticFieldOffset", Field.class)
            .invoke(allocator, paper);
        unsafe.getMethod("putObject", Object.class, long.class, Object.class)
            .invoke(allocator, base, offset, item);
    }
}
