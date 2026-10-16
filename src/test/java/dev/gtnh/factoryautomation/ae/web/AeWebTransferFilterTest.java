package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.EnumMap;
import java.util.Map;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.config.FuzzyMode;
import appeng.api.config.Upgrades;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.util.IConfigManager;
import appeng.parts.automation.PartExportBus;
import appeng.parts.automation.PartImportBus;
import appeng.tile.inventory.IAEStackInventory;
import appeng.util.item.AEItemStack;
import dev.gtnh.factoryautomation.ae.CategoryCardSettings;
import dev.gtnh.factoryautomation.ae.CategoryPartitionList;
import dev.gtnh.factoryautomation.ae.ItemCategory;
import dev.gtnh.factoryautomation.item.CategoryFilterCardItem;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class AeWebTransferFilterTest {

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @AfterClass
    public static void restore() throws Exception {
        AeWebPlanTest.restoreVanilla();
        CategoryPartitionList.clearCache();
    }

    @Test
    public void emptyImportAcceptsAllButExportNeedsAnEnabledConfiguredSlot() throws Exception {
        Policy policy = new Policy();
        TestImport input = allocate(TestImport.class);
        input.policy = policy;
        TestExport output = allocate(TestExport.class);
        output.policy = policy;
        IAEItemStack resource = AEItemStack.create(ToolBagTestItems.ordinary(1));
        assertTrue(AeWebTransfers.automationAllows(input, resource));
        assertFalse(AeWebTransfers.automationAllows(output, resource));
        policy.config.putAEStackInSlot(8, resource);
        assertFalse(AeWebTransfers.automationAllows(output, resource));
        policy.upgrades.put(Upgrades.CAPACITY, 2);
        assertTrue(AeWebTransfers.automationAllows(output, resource));
        assertTrue(AeWebTransfers.automationAllows(input, resource));
        assertFalse(AeWebTransfers.automationAllows(input, AEItemStack.create(ToolBagTestItems.ordinary(1))));
    }

    @Test
    public void nativeFuzzyCardAllowsDamageVariantsOnlyWhenInstalled() throws Exception {
        Policy policy = new Policy();
        TestExport bus = allocate(TestExport.class);
        bus.policy = policy;
        Item tool = ToolBagTestItems.ordinary(1)
            .getItem()
            .setMaxDamage(100);
        IAEItemStack configured = AEItemStack.create(new ItemStack(tool, 1, 10));
        IAEItemStack resource = AEItemStack.create(new ItemStack(tool, 1, 80));
        policy.config.putAEStackInSlot(0, configured);
        assertFalse(AeWebTransfers.automationAllows(bus, resource));
        policy.upgrades.put(Upgrades.FUZZY, 1);
        assertTrue(AeWebTransfers.automationAllows(bus, resource));
    }

    @Test
    public void oreAndCategoryCardsReplaceSlotFiltersAndEmptyCategoryMatchesNothing() throws Exception {
        Policy policy = new Policy();
        TestImport bus = allocate(TestImport.class);
        bus.policy = policy;
        Item ingotItem = new Item();
        cpw.mods.fml.common.registry.GameRegistry.registerItem(ingotItem, "network_diagnostic_ingot");
        OreDictionary.registerOre("ingotNetworkDiagnosticTest", new ItemStack(ingotItem));
        IAEItemStack ingot = AEItemStack.create(new ItemStack(ingotItem));
        IAEItemStack other = AEItemStack.create(ToolBagTestItems.ordinary(1));
        policy.upgrades.put(Upgrades.ORE_FILTER, 1);
        policy.filter = "ingotNetworkDiagnosticTest";
        assertTrue(AeWebTransfers.automationAllows(bus, ingot));
        assertFalse(AeWebTransfers.automationAllows(bus, other));
        policy.card = new ItemStack(new CategoryFilterCardItem());
        assertFalse(AeWebTransfers.automationAllows(bus, ingot));
        CategoryCardSettings.write(policy.card, ItemCategory.INGOT.bit());
        policy.filter = "deliberately_nonmatching_legacy_filter";
        assertTrue(AeWebTransfers.automationAllows(bus, ingot));
        assertFalse(AeWebTransfers.automationAllows(bus, other));
    }

    private static final class Policy {

        final IAEStackInventory config = new IAEStackInventory(null, 9);
        final Map<Upgrades, Integer> upgrades = new EnumMap<>(Upgrades.class);
        String filter = "";
        ItemStack card;
        final IInventory inventory = (IInventory) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IInventory.class },
            (proxy, method, args) -> switch (method.getName()) {
            case "getSizeInventory" -> 1;
            case "getStackInSlot" -> card;
            default -> throw new AssertionError("Only upgrade configuration may be read: " + method.getName());
            });
        final IConfigManager settings = (IConfigManager) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IConfigManager.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("getSetting")) return FuzzyMode.IGNORE_ALL;
                throw new AssertionError(method.getName());
            });
    }

    private static final class TestImport extends PartImportBus {

        Policy policy;

        private TestImport() {
            super(null);
        }

        public IInventory getInventoryByName(String name) {
            return policy.inventory;
        }

        public IAEStackInventory getAEInventoryByName(StorageName name) {
            return policy.config;
        }

        public int getInstalledUpgrades(Upgrades type) {
            return policy.upgrades.getOrDefault(type, 0);
        }

        public String getFilter() {
            return policy.filter;
        }

        public IConfigManager getConfigManager() {
            return policy.settings;
        }
    }

    private static final class TestExport extends PartExportBus {

        Policy policy;

        private TestExport() {
            super(null);
        }

        public IInventory getInventoryByName(String name) {
            return policy.inventory;
        }

        public IAEStackInventory getAEInventoryByName(StorageName name) {
            return policy.config;
        }

        public int getInstalledUpgrades(Upgrades type) {
            return policy.upgrades.getOrDefault(type, 0);
        }

        public String getFilter() {
            return policy.filter;
        }

        public IConfigManager getConfigManager() {
            return policy.settings;
        }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field field = allocator.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(
            allocator.getMethod("allocateInstance", Class.class)
                .invoke(field.get(null), type));
    }
}
