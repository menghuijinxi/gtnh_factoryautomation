package dev.gtnh.factoryautomation.ae;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.config.IncludeExclude;
import appeng.api.config.Upgrades;
import appeng.api.implementations.items.IUpgradeModule;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEItemStack;
import appeng.items.contents.CellUpgrades;
import appeng.items.storage.ItemViewCell;
import appeng.me.storage.StorageBusInventoryHandler;
import appeng.parts.automation.StackUpgradeInventory;
import appeng.util.inv.ItemSlot;
import appeng.util.prioitylist.MergedPriorityList;
import appeng.util.prioitylist.OreFilteredList;
import dev.gtnh.factoryautomation.ae.wireless.WirelessAEUpgradesTest;
import dev.gtnh.factoryautomation.item.CategoryFilterCardItem;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

/** Native AE acceptance, storage access/filter decisions and view-cell merging, without a running game. */
public class CategoryFilterCompatibilityTest {

    private Map<ItemStack, Integer> supported;

    @BeforeClass
    public static void initializeAeQueries() throws Exception {
        WirelessAEUpgradesTest.initializeHeadlessModQueries();
    }

    @AfterClass
    public static void restoreAeQueries() throws Exception {
        WirelessAEUpgradesTest.restoreModQueries();
    }

    @Before
    public void preserveUpgradeRegistry() throws Exception {
        supported = new HashMap<>(Upgrades.ORE_FILTER.getSupported());
        // Exercise real equipment classification without bootstrapping Forge's vanilla ore registrations.
        Field classifier = CategoryPartitionList.class.getDeclaredField("sharedClassifier");
        classifier.setAccessible(true);
        classifier.set(null, new CategoryClassifier(stack -> 0));
    }

    @After
    public void restoreUpgradeRegistry() {
        Upgrades.ORE_FILTER.getSupported()
            .clear();
        Upgrades.ORE_FILTER.getSupported()
            .putAll(supported);
        CategoryPartitionList.clearCache();
    }

    @Test
    public void categoryAndOreCardsHaveIdenticalNativeHostAcceptanceAndShareOneSlot() {
        ItemStack category = card(ItemCategory.SWORD.bit());
        ItemStack ore = new ItemStack(new UpgradeCard(Upgrades.ORE_FILTER));
        Item hosts = new Item().setHasSubtypes(true);
        // Native parts, cells, view cells and replacement wireless items all use this AE registry contract.
        for (int type = 0; type < 20; type++) {
            ItemStack host = new ItemStack(hosts, 1, type);
            Upgrades.ORE_FILTER.registerItem(host, 1);
            StackUpgradeInventory upgrades = new StackUpgradeInventory(host, null, 4);
            assertTrue(upgrades.isItemValidForSlot(0, ore));
            assertTrue(upgrades.isItemValidForSlot(0, category));
            upgrades.setInventorySlotContents(0, category.copy());
            assertEquals(1, upgrades.getInstalledUpgrades(Upgrades.ORE_FILTER));
            assertFalse(upgrades.isItemValidForSlot(1, ore));
            assertFalse(upgrades.isItemValidForSlot(1, category));
            upgrades.setInventorySlotContents(0, ore.copy());
            assertFalse(upgrades.isItemValidForSlot(1, category));
            upgrades.setInventorySlotContents(0, null);
            assertTrue(upgrades.isItemValidForSlot(0, category));
        }
        StackUpgradeInventory unsupported = new StackUpgradeInventory(new ItemStack(hosts, 1, 100), null, 4);
        assertFalse(unsupported.isItemValidForSlot(0, ore));
        assertFalse(unsupported.isItemValidForSlot(0, category));
    }

    @Test
    public void cellUpgradeInventoryPersistsTheActualCardAndItsCategorySettings() {
        ItemStack cell = new ItemStack(ToolBagTestItems.register(new Item()));
        Upgrades.ORE_FILTER.registerItem(cell, 1);
        int mask = ItemCategory.SWORD.bit() | ItemCategory.HELMET.bit();
        CellUpgrades upgrades = new CellUpgrades(cell, 2);
        assertTrue(upgrades.isItemValidForSlot(0, card(mask)));
        upgrades.setInventorySlotContents(0, card(mask));
        CellUpgrades loaded = new CellUpgrades(cell.copy(), 2);
        assertTrue(CategoryCards.isCard(loaded.getStackInSlot(0)));
        assertEquals(mask, CategoryCardSettings.read(loaded.getStackInSlot(0)));
        assertEquals(1, loaded.getInstalledUpgrades(Upgrades.ORE_FILTER));
        assertFalse(loaded.isItemValidForSlot(1, card(mask)));
    }

    @Test
    public void nativeStorageBusFiltersInsertionAndOptionalExtractionWithoutChangingAccessRules() {
        StorageBusInventoryHandler<IAEItemStack> handler = handler();
        CategoryPartitionList filter = new CategoryPartitionList(ItemCategory.SWORD.bit() | ItemCategory.HELMET.bit());
        handler.setPartitionList(filter);
        handler.setExtractPartitionList(filter);
        IAEItemStack sword = stack(new ItemStack(new ItemSword(Item.ToolMaterial.GOLD), 1, 9));
        IAEItemStack helmet = stack(new ItemStack(new ItemArmor(ItemArmor.ArmorMaterial.IRON, 0, 0)));
        IAEItemStack other = stack(new ItemStack(new Item()));
        assertTrue(handler.canAccept(sword));
        assertTrue(handler.canAccept(helmet));
        assertFalse(handler.canAccept(other));
        assertNull(handler.injectItems(sword, Actionable.MODULATE, null));
        assertSame(other, handler.injectItems(other, Actionable.MODULATE, null));
        assertSame(other, handler.extractItems(other, Actionable.SIMULATE, null));
        handler.setIsExtractFilterActive(true);
        assertSame(sword, handler.extractItems(sword, Actionable.SIMULATE, null));
        assertNull(handler.extractItems(other, Actionable.SIMULATE, null));
        assertNull(handler.getAvailableItem(other, 0));
        handler.setBaseAccess(AccessRestriction.READ);
        assertFalse(handler.canAccept(sword));
        assertSame(sword, handler.extractItems(sword, Actionable.SIMULATE, null));
    }

    @Test
    public void inverterUsesTheNativeComplementForStorageAndExtraction() {
        StorageBusInventoryHandler<IAEItemStack> handler = handler();
        CategoryPartitionList filter = new CategoryPartitionList(ItemCategory.SWORD.bit());
        handler.setPartitionList(filter);
        handler.setExtractPartitionList(filter);
        handler.setWhitelist(IncludeExclude.BLACKLIST);
        handler.setIsExtractFilterActive(true);
        IAEItemStack sword = stack(new ItemStack(new ItemSword(Item.ToolMaterial.IRON)));
        IAEItemStack other = stack(new ItemStack(new Item()));
        assertFalse(handler.canAccept(sword));
        assertTrue(handler.canAccept(other));
        assertNull(handler.extractItems(sword, Actionable.SIMULATE, null));
        assertSame(other, handler.extractItems(other, Actionable.SIMULATE, null));
    }

    @Test
    public void emptySelectionIsAnActiveMatchNothingFilterInsteadOfUnrestrictedStorage() {
        CategoryPartitionList filter = new CategoryPartitionList(0);
        assertFalse(filter.isEmpty());
        assertFalse(filter.isListed(null));
        StorageBusInventoryHandler<IAEItemStack> handler = handler();
        handler.setPartitionList(filter);
        handler.setExtractPartitionList(filter);
        handler.setIsExtractFilterActive(true);
        IAEItemStack sword = stack(new ItemStack(new ItemSword(Item.ToolMaterial.IRON)));
        assertFalse(handler.canAccept(sword));
        assertNull(handler.extractItems(sword, Actionable.SIMULATE, null));
        handler.setWhitelist(IncludeExclude.BLACKLIST);
        assertTrue(handler.canAccept(sword));
        assertSame(sword, handler.extractItems(sword, Actionable.SIMULATE, null));
    }

    @Test
    public void installingAndRemovingCategoryCardSwitchesOnlyItsOwnPartition() {
        IInventory upgrades = new InventoryBasic("upgrades", false, 4);
        OreFilteredList nativeFilter = CategoryCards.partition(upgrades, "nativeOre*");
        assertEquals(OreFilteredList.class, nativeFilter.getClass());
        upgrades.setInventorySlotContents(0, card(ItemCategory.SWORD.bit()));
        OreFilteredList category = CategoryCards.partition(upgrades, "nativeOre*");
        assertTrue(category instanceof CategoryPartitionList);
        assertTrue(category.isListed(stack(new ItemStack(new ItemSword(Item.ToolMaterial.GOLD)))));
        upgrades.setInventorySlotContents(0, null);
        assertEquals(
            OreFilteredList.class,
            CategoryCards.partition(upgrades, "nativeOre*")
                .getClass());
    }

    @Test
    public void viewCellsCombinePositiveAndNegativeCategoriesAndIgnoreDisabledCells() throws Exception {
        ItemStack swordView = view(card(ItemCategory.SWORD.bit()), false);
        ItemStack helmetView = view(card(ItemCategory.HELMET.bit()), false);
        ItemStack excludeSword = view(card(ItemCategory.SWORD.bit()), true);
        MergedPriorityList<IAEItemStack> merged = new MergedPriorityList<>();
        CategoryCards.addViewCategories(new ItemStack[] { swordView, helmetView, excludeSword }, merged);
        assertFalse(merged.isEmpty());
        assertFalse(merged.isListed(stack(new ItemStack(new ItemSword(Item.ToolMaterial.IRON)))));
        assertTrue(merged.isListed(stack(new ItemStack(new ItemArmor(ItemArmor.ArmorMaterial.GOLD, 0, 0)))));
        assertFalse(merged.isListed(stack(new ItemStack(new Item()))));
        swordView.setTagCompound(new NBTTagCompound());
        swordView.getTagCompound()
            .setBoolean("disabled", true);
        MergedPriorityList<IAEItemStack> disabled = new MergedPriorityList<>();
        CategoryCards.addViewCategories(new ItemStack[] { null, swordView }, disabled);
        assertTrue(disabled.isEmpty());
    }

    @Test
    public void categoryViewCellsIgnoreStoredRegexAndLeaveNativeOreFiltersUntouched() throws Exception {
        ItemStack categoryView = view(card(ItemCategory.SWORD.bit()), false);
        FakeViewCell cell = (FakeViewCell) categoryView.getItem();
        assertEquals("", CategoryCards.viewOreFilter(cell, categoryView));
        cell.upgrades.setInventorySlotContents(0, new ItemStack(new UpgradeCard(Upgrades.ORE_FILTER)));
        assertEquals("oldStoredOre*", CategoryCards.viewOreFilter(cell, categoryView));
        MergedPriorityList<IAEItemStack> merged = new MergedPriorityList<>();
        OreFilteredList original = new OreFilteredList("oldStoredOre*") {

            @Override
            public boolean isListed(IAEItemStack item) {
                return item.getItemStack()
                    .getItem() instanceof ItemSword;
            }
        };
        merged.addNewList(original, true);
        CategoryCards.addViewCategories(new ItemStack[] { categoryView }, merged);
        assertTrue(merged.isListed(stack(new ItemStack(new ItemSword(Item.ToolMaterial.IRON)))));
        assertFalse(merged.isListed(stack(new ItemStack(new Item()))));
    }

    @Test
    public void repeatedEnchantedAndWornVariantsReuseClassificationWithoutScanningAnInventory() {
        AtomicInteger classified = new AtomicInteger();
        CategoryClassifier classifier = new CategoryClassifier(stack -> {
            classified.incrementAndGet();
            return 0;
        });
        CategoryPartitionList filter = new CategoryPartitionList(ItemCategory.SWORD.bit(), classifier);
        Item sword = new ItemSword(Item.ToolMaterial.IRON);
        for (int i = 0; i < 10000; i++) {
            ItemStack variant = new ItemStack(sword, 1, i % 200);
            variant.setTagCompound(new NBTTagCompound());
            variant.getTagCompound()
                .setInteger("enchantmentVariant", i);
            assertTrue(filter.matches(variant));
        }
        assertEquals(1, classified.get());
    }

    @Test
    public void integratedServerAndClientViewsCanShareTheClassificationCache() throws Exception {
        AtomicInteger classified = new AtomicInteger();
        CategoryClassifier classifier = new CategoryClassifier(stack -> {
            classified.incrementAndGet();
            return 0;
        });
        Item sword = new ItemSword(Item.ToolMaterial.IRON);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (int worker = 0; worker < 4; worker++) {
                results.add(workers.submit(() -> {
                    start.await();
                    for (int wear = 0; wear < 1000; wear++) {
                        assertEquals(ItemCategory.SWORD.bit(), classifier.classify(new ItemStack(sword, 1, wear)));
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : results) result.get(10, TimeUnit.SECONDS);
            assertEquals(1, classified.get());
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    public void importsSkipOtherCategoriesAndNonExtractableSlotsAndRespectNativeBudget() {
        IAEItemStack sword = stack(new ItemStack(new ItemSword(Item.ToolMaterial.IRON)));
        IAEItemStack helmet = stack(new ItemStack(new ItemArmor(ItemArmor.ArmorMaterial.GOLD, 0, 0)));
        IAEItemStack ordinary = stack(new ItemStack(new Item()));
        List<ItemSlot> slots = Arrays
            .asList(slot(ordinary, true), slot(sword, false), slot(helmet, true), slot(sword, true));
        AtomicInteger budget = new AtomicInteger(2);
        List<IAEItemStack> imported = new ArrayList<>();
        CategoryImports
            .importMatching(ItemCategory.SWORD.bit() | ItemCategory.HELMET.bit(), slots, budget::get, item -> {
                imported.add(item);
                budget.decrementAndGet();
                return true;
            });
        assertEquals(Arrays.asList(helmet, sword), imported);
        assertEquals(0, budget.get());
    }

    @Test
    public void fullDestinationOrZeroProgressDoesNotLoopForeverAndEmptySelectionDoesNoWork() {
        AtomicInteger calls = new AtomicInteger();
        List<ItemSlot> slots = Arrays.asList(slot(stack(new ItemStack(new ItemSword(Item.ToolMaterial.IRON))), true));
        CategoryImports.importMatching(ItemCategory.SWORD.bit(), slots, () -> 64, item -> {
            calls.incrementAndGet();
            return false;
        });
        assertEquals(1, calls.get());
        CategoryImports.importMatching(0, slots, () -> 64, item -> {
            fail("Empty selection may not import");
            return true;
        });
    }

    private static ItemStack card(int mask) {
        ItemStack stack = new ItemStack(ToolBagTestItems.register(new CategoryFilterCardItem()));
        CategoryCardSettings.write(stack, mask);
        return stack;
    }

    @SuppressWarnings("unchecked")
    private static StorageBusInventoryHandler<IAEItemStack> handler() {
        IMEInventoryHandler<IAEItemStack> inventory = (IMEInventoryHandler<IAEItemStack>) Proxy.newProxyInstance(
            IMEInventoryHandler.class.getClassLoader(),
            new Class<?>[] { IMEInventoryHandler.class },
            (proxy, method, args) -> switch (method.getName()) {
            case "getAccess" -> AccessRestriction.READ_WRITE;
            case "canAccept" -> true;
            case "injectItems" -> null;
            case "extractItems", "getAvailableItem" -> args[0];
            default -> throw new AssertionError(method.getName());
            });
        // This native handler uses the supplied handler directly; a stack-type factory is only needed for raw storage.
        return new StorageBusInventoryHandler<>(inventory, null);
    }

    private static IAEItemStack stack(ItemStack item) {
        return (IAEItemStack) Proxy.newProxyInstance(
            IAEItemStack.class.getClassLoader(),
            new Class<?>[] { IAEItemStack.class },
            (proxy, method, args) -> switch (method.getName()) {
            case "getItemStack" -> item;
            case "isItem" -> true;
            case "isFluid" -> false;
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> "test AE stack";
            default -> throw new AssertionError(method.getName());
            });
    }

    private static ItemSlot slot(IAEItemStack item, boolean extractable) {
        ItemSlot slot = new ItemSlot() {

            @Override
            public IAEItemStack getAEItemStack() {
                return item;
            }
        };
        slot.setExtractable(extractable);
        return slot;
    }

    private static ItemStack view(ItemStack card, boolean inverter) throws Exception {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field unsafe = allocator.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        FakeViewCell cell = (FakeViewCell) allocator.getMethod("allocateInstance", Class.class)
            .invoke(unsafe.get(null), FakeViewCell.class);
        // Unsafe skips Item's FML delegate initialization; restore it so real ItemStack.getItem() works.
        Field delegate = Item.class.getDeclaredField("delegate");
        delegate.setAccessible(true);
        delegate.set(
            cell,
            Item.itemRegistry.getClass()
                .getMethod("getDelegate", Object.class, Class.class)
                .invoke(Item.itemRegistry, cell, Item.class));
        cell.upgrades = new InventoryBasic("upgrades", false, 2);
        cell.upgrades.setInventorySlotContents(0, card);
        if (inverter) cell.upgrades.setInventorySlotContents(1, new ItemStack(new UpgradeCard(Upgrades.INVERTER)));
        return new ItemStack(ToolBagTestItems.register(cell));
    }

    private static final class FakeViewCell extends ItemViewCell {

        private IInventory upgrades;

        @Override
        public IInventory getUpgradesInventory(ItemStack stack) {
            return upgrades;
        }

        @Override
        public String getOreFilter(ItemStack stack) {
            return "oldStoredOre*";
        }

        @Override
        public boolean getViewMode(ItemStack stack) {
            return !stack.hasTagCompound() || !stack.getTagCompound()
                .getBoolean("disabled");
        }
    }

    private static final class UpgradeCard extends Item implements IUpgradeModule {

        private final Upgrades type;

        private UpgradeCard(Upgrades type) {
            this.type = type;
        }

        @Override
        public Upgrades getType(ItemStack stack) {
            return type;
        }
    }
}
