package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.config.Upgrades;
import appeng.api.implementations.items.IUpgradeModule;
import appeng.parts.automation.StackUpgradeInventory;
import cpw.mods.fml.common.Loader;

/** Exercise AE's actual card acceptance, installed limits and NBT with the replacement machine item. */
public class WirelessAEUpgradesTest {

    private static final AtomicInteger IDS = new AtomicInteger(6000);
    private static Loader previousLoader;
    private final Map<Upgrades, Map<ItemStack, Integer>> previous = new EnumMap<>(Upgrades.class);

    @BeforeClass
    public static void initializeHeadlessModQueries() throws Exception {
        // Platform's static optional-mod queries require a Loader, but constructing one requires LaunchWrapper.
        Field loaderInstance = Loader.class.getDeclaredField("instance");
        loaderInstance.setAccessible(true);
        previousLoader = (Loader) loaderInstance.get(null);
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field unsafe = allocator.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        Loader loader = (Loader) allocator.getMethod("allocateInstance", Class.class)
            .invoke(unsafe.get(null), Loader.class);
        Field namedMods = Loader.class.getDeclaredField("namedMods");
        namedMods.setAccessible(true);
        namedMods.set(loader, Collections.emptyMap());
        loaderInstance.set(null, loader);
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 288, "minecraft:feather", new Item());
    }

    @AfterClass
    public static void restoreModQueries() throws Exception {
        Field loaderInstance = Loader.class.getDeclaredField("instance");
        loaderInstance.setAccessible(true);
        loaderInstance.set(null, previousLoader);
    }

    @Before
    public void preserveRegistry() {
        for (Upgrades upgrade : Upgrades.values()) previous.put(upgrade, new HashMap<>(upgrade.getSupported()));
    }

    @After
    public void restoreRegistry() {
        for (Upgrades upgrade : Upgrades.values()) {
            upgrade.getSupported()
                .clear();
            upgrade.getSupported()
                .putAll(previous.get(upgrade));
        }
    }

    @Test
    public void replacementInterfaceAcceptsThreePatternCardsAndRejectsTheFourth() {
        // Both full interfaces identify themselves to AE with a different item from their native counterpart.
        for (int type = 0; type < 2; type++) {
            ItemStack original = new ItemStack(new Item());
            ItemStack wireless = new ItemStack(new Item());
            Upgrades.PATTERN_CAPACITY.registerItem(original, 3);
            StackUpgradeInventory slots = new StackUpgradeInventory(wireless, null, 4);
            ItemStack card = new ItemStack(new Card(Upgrades.PATTERN_CAPACITY));
            assertFalse(slots.isItemValidForSlot(0, card));
            WirelessAEUpgrades.mirror(original, wireless);
            for (int slot = 0; slot < 3; slot++) {
                assertTrue(slots.isItemValidForSlot(slot, card));
                slots.setInventorySlotContents(slot, card.copy());
                assertEquals(slot + 1, slots.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY));
            }
            assertFalse(slots.isItemValidForSlot(3, card));
            slots.setInventorySlotContents(1, null);
            assertTrue(slots.isItemValidForSlot(1, card));
        }
    }

    @Test
    public void patternCardsRemainInstalledAfterSavingAndReloading() throws Exception {
        ItemStack original = new ItemStack(new Item()), wireless = new ItemStack(new Item());
        Card patternCard = new Card(Upgrades.PATTERN_CAPACITY);
        int id = IDS.getAndIncrement();
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, id, "factoryautomation_test:pattern_card_" + id, patternCard);
        Upgrades.PATTERN_CAPACITY.registerItem(original, 3);
        WirelessAEUpgrades.mirror(original, wireless);
        StackUpgradeInventory slots = new StackUpgradeInventory(wireless, null, 4);
        for (int slot = 0; slot < 3; slot++) slots.setInventorySlotContents(slot, new ItemStack(patternCard));
        NBTTagCompound saved = new NBTTagCompound();
        slots.writeToNBT(saved, "upgrades");
        StackUpgradeInventory loaded = new StackUpgradeInventory(wireless, null, 4);
        loaded.readFromNBT(saved, "upgrades");
        assertEquals(3, loaded.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY));
        for (int slot = 0; slot < 3; slot++) assertSame(
            patternCard,
            loaded.getStackInSlot(slot)
                .getItem());
        assertFalse(loaded.isItemValidForSlot(3, new ItemStack(patternCard)));
    }

    @Test
    public void nativeCardTypesAndLimitsArePreservedWithoutGrantingUnrelatedUpgrades() {
        ItemStack original = new ItemStack(new Item()), wireless = new ItemStack(new Item());
        Upgrades.PATTERN_CAPACITY.registerItem(original, 3);
        Upgrades.CRAFTING.registerItem(original, 1);
        Upgrades.FUZZY.registerItem(original, 3);
        Upgrades.LOCK_CRAFTING.registerItem(original, 1);
        Upgrades.SPEED.registerItem(new ItemStack(new Item()), 5);
        WirelessAEUpgrades.mirror(original, wireless);
        StackUpgradeInventory slots = new StackUpgradeInventory(wireless, null, 4);
        assertEquals(3, slots.getMaxInstalled(Upgrades.PATTERN_CAPACITY));
        assertEquals(1, slots.getMaxInstalled(Upgrades.CRAFTING));
        assertEquals(3, slots.getMaxInstalled(Upgrades.FUZZY));
        assertEquals(1, slots.getMaxInstalled(Upgrades.LOCK_CRAFTING));
        assertEquals(0, slots.getMaxInstalled(Upgrades.SPEED));
        assertFalse(slots.isItemValidForSlot(0, new ItemStack(new Card(Upgrades.SPEED))));
    }

    @Test
    public void nativeMetadataDistinguishesSupportedDevicesWhileSettingsDoNotChangeAcceptance() {
        Item parts = new Item().setHasSubtypes(true);
        ItemStack iface = new ItemStack(parts, 1, 440), storageBus = new ItemStack(parts, 1, 220);
        Upgrades.PATTERN_CAPACITY.registerItem(iface, 3);
        iface = iface.copy();
        NBTTagCompound settings = new NBTTagCompound();
        settings.setString("displayName", "configured native interface");
        iface.setTagCompound(settings);
        ItemStack wirelessInterface = new ItemStack(new Item()), wirelessBus = new ItemStack(new Item());
        WirelessAEUpgrades.mirror(iface, wirelessInterface);
        WirelessAEUpgrades.mirror(storageBus, wirelessBus);
        assertEquals(
            3,
            new StackUpgradeInventory(wirelessInterface, null, 4).getMaxInstalled(Upgrades.PATTERN_CAPACITY));
        assertEquals(0, new StackUpgradeInventory(wirelessBus, null, 4).getMaxInstalled(Upgrades.PATTERN_CAPACITY));
    }

    private static final class Card extends Item implements IUpgradeModule {

        private final Upgrades type;

        private Card(Upgrades type) {
            this.type = type;
        }

        @Override
        public Upgrades getType(ItemStack stack) {
            return type;
        }
    }
}
