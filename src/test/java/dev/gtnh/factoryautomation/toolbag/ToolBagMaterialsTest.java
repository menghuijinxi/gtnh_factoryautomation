package dev.gtnh.factoryautomation.toolbag;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import com.gtnewhorizon.structurelib.SortedRegistry;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.util.InventoryUtility;
import com.gtnewhorizon.structurelib.util.InventoryUtility.ItemStackExtractor;
import com.gtnewhorizon.structurelib.util.InventoryUtility.ItemStackExtractor.APIType;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventBus;

public class ToolBagMaterialsTest {

    private static Loader previousLoader;
    private static EventBus previousBus;
    private static Item previousDiamond;

    @BeforeClass
    public static void registerProjectorSource() throws ReflectiveOperationException {
        ToolBagTestItems.initializeVanillaHelper();
        // StructureLib's ordered registries subscribe to Forge's event bus, without starting LaunchWrapper.
        Field loaderInstance = Loader.class.getDeclaredField("instance");
        loaderInstance.setAccessible(true);
        previousLoader = (Loader) loaderInstance.get(null);
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field unsafe = allocator.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        // GTNHLib's actualDamage helper uses the vanilla diamond item; no crafting registry bootstrap is needed.
        previousDiamond = Items.diamond;
        setDiamond(previousDiamond == null ? new Item() : previousDiamond);
        Loader loader = (Loader) allocator.getMethod("allocateInstance", Class.class)
            .invoke(unsafe.get(null), Loader.class);
        Field namedMods = Loader.class.getDeclaredField("namedMods");
        namedMods.setAccessible(true);
        namedMods.set(loader, Collections.emptyMap());
        loaderInstance.set(null, loader);
        Field eventBus = FMLCommonHandler.class.getDeclaredField("eventBus");
        eventBus.setAccessible(true);
        previousBus = (EventBus) eventBus.get(FMLCommonHandler.instance());
        eventBus.set(FMLCommonHandler.instance(), new EventBus() {

            @Override
            public void register(Object target) {}
        });
        ToolBagMaterials.register();
    }

    @AfterClass
    public static void restoreLoader() throws ReflectiveOperationException {
        Field loaderInstance = Loader.class.getDeclaredField("instance");
        loaderInstance.setAccessible(true);
        loaderInstance.set(null, previousLoader);
        Field eventBus = FMLCommonHandler.class.getDeclaredField("eventBus");
        eventBus.setAccessible(true);
        eventBus.set(FMLCommonHandler.instance(), previousBus);
        setDiamond(previousDiamond);
    }

    @After
    public void clearSessions() {
        ToolBagRuntime.clear();
    }

    @Test
    public void projectorQueriesStoredItemsWithoutChangingBagNbtThenConsumesOnlyRequestedAmount() throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        ItemStack material = ToolBagTestItems.ordinary(12);
        ItemStack bag = bag(material);
        player.inventory.setInventorySlotContents(20, bag);
        NBTTagCompound before = (NBTTagCompound) bag.getTagCompound()
            .copy();
        IItemSource source = IItemSource.fromPlayer(player);
        assertEquals(12, count(source.take(stack -> stack.getItem() == material.getItem(), true, 72)));
        assertEquals(before, bag.getTagCompound());
        assertEquals(5, count(source.take(stack -> stack.getItem() == material.getItem(), false, 5)));
        assertEquals(
            7,
            ToolBagContents.read(bag)
                .get(0).stackSize);
        assertTrue(source.takeAll(request(material, 7), false));
        assertNull(
            ToolBagContents.read(bag)
                .get(0));
        assertFalse(source.takeOne(request(material, 1), true));
    }

    @Test
    public void preciseExtractionCombinesBagsAndSlotsWithoutMixingMetadataOrNbt() throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        ItemStack matching = ToolBagTestItems.ordinary(3);
        matching.setTagCompound(new NBTTagCompound());
        matching.getTagCompound()
            .setString("variant", "target");
        ItemStack otherNbt = matching.copy();
        otherNbt.getTagCompound()
            .setString("variant", "other");
        ItemStack otherMeta = matching.copy();
        otherMeta.setItemDamage(1);
        ItemStack first = bag(matching, otherNbt, otherMeta);
        ItemStack second = bag(request(matching, 4));
        player.inventory.setInventorySlotContents(2, first);
        player.inventory.setInventorySlotContents(35, second);
        IItemSource source = IItemSource.fromPlayer(player);
        assertFalse(source.takeAll(request(matching, 8), true));
        assertEquals(
            3,
            ToolBagContents.read(first)
                .get(0).stackSize);
        assertTrue(source.takeAll(request(matching, 7), false));
        assertNull(
            ToolBagContents.read(first)
                .get(0));
        assertNull(
            ToolBagContents.read(second)
                .get(0));
        assertEquals(
            3,
            ToolBagContents.read(first)
                .get(1).stackSize);
        assertEquals(
            3,
            ToolBagContents.read(first)
                .get(2).stackSize);
    }

    @Test
    public void activeBagRemainsSearchableAndExtractionSurvivesSessionReloadAndRestore() throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        ItemStack material = ToolBagTestItems.ordinary(9);
        ItemStack bag = bag(ToolBagTestItems.tool(), material);
        ToolBagSession session = new ToolBagSession(bag, 3);
        ItemStack equipped = session.select(0, null);
        player.inventory.setInventorySlotContents(3, equipped);
        ToolBagRuntime.applySnapshot(player, session);
        assertTrue(
            IItemSource.fromPlayer(player)
                .takeAll(request(material, 6), false));
        assertSame(equipped, player.inventory.getStackInSlot(3));
        ToolBagRuntime.clear();
        assertEquals(
            3,
            ToolBagContents.read(ToolBagRuntime.session(player).bag)
                .get(1).stackSize);
        ToolBagRuntime.restore(player);
        ItemStack restored = player.inventory.getStackInSlot(3);
        assertTrue(ToolBagContents.isBag(restored));
        assertEquals(
            3,
            ToolBagContents.read(restored)
                .get(1).stackSize);
        assertNotNull(
            ToolBagContents.read(restored)
                .get(0));
    }

    @Test
    public void selectedStackIsCountedOnlyOnceAndLooseInventoryKeepsDefaultPriority() throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        ItemStack material = ToolBagTestItems.ordinary(3);
        ItemStack bag = bag(material, request(material, 5));
        ToolBagSession session = new ToolBagSession(bag, 3);
        player.inventory.setInventorySlotContents(3, session.select(0, null));
        ToolBagRuntime.applySnapshot(player, session);
        assertEquals(
            8,
            count(
                IItemSource.fromPlayer(player)
                    .take(stack -> stack.getItem() == material.getItem(), true, 20)));
        ToolBagRuntime.restore(player);
        player.inventory.setInventorySlotContents(1, request(material, 2));
        assertTrue(
            IItemSource.fromPlayer(player)
                .takeAll(request(material, 2), false));
        assertNull(player.inventory.getStackInSlot(1));
        assertEquals(
            3,
            ToolBagContents.read(bag)
                .get(0).stackSize);
    }

    @Test
    public void projectorPlayerSettingsCanDisableOrPrioritizeToolBagSource() throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        ItemStack material = ToolBagTestItems.ordinary(5);
        ItemStack bag = bag(material);
        player.inventory.setInventorySlotContents(10, bag);
        SortedRegistry<?> providers = SortedRegistry.getRegistry("inventoryProviders");
        providers.registerOrdering(player, Collections.emptyList(), Collections.singletonList(ToolBagMaterials.KEY));
        assertEquals(
            0,
            count(
                IItemSource.fromPlayer(player)
                    .take(stack -> stack.getItem() == material.getItem(), true, 5)));
        providers.registerOrdering(player, Collections.singletonList(ToolBagMaterials.KEY), Collections.emptyList());
        player.inventory.setInventorySlotContents(0, request(material, 5));
        assertTrue(
            IItemSource.fromPlayer(player)
                .takeAll(request(material, 2), false));
        assertEquals(5, player.inventory.getStackInSlot(0).stackSize);
        assertEquals(
            3,
            ToolBagContents.read(bag)
                .get(0).stackSize);
    }

    @Test
    public void storedTerminalUsesExistingOrderedExtractorsAndPersistsTheirActualNbtChanges() throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        ItemStack terminal = ToolBagTestItems.tool();
        terminal.setTagCompound(new NBTTagCompound());
        terminal.getTagCompound()
            .setInteger("stock", 6);
        ItemStack material = ToolBagTestItems.ordinary(1);
        ItemStack bag = bag(terminal);
        player.inventory.setInventorySlotContents(12, bag);
        InventoryUtility.registerStackExtractor("test-tool-bag-terminal", new ItemStackExtractor() {

            @Override
            public boolean isAPIImplemented(APIType type) {
                return type == APIType.MAIN || type == APIType.IS_VALID_SOURCE;
            }

            @Override
            public boolean isValidSource(ItemStack stack, EntityPlayerMP actor) {
                return stack.getItem() == terminal.getItem();
            }

            @Override
            public int takeFromStack(java.util.function.Predicate<ItemStack> predicate, boolean simulate, int count,
                InventoryUtility.ItemStackCounter store, ItemStack stack, ItemStack filter, EntityPlayerMP actor) {
                assertSame(player, actor);
                if (!predicate.test(material)) return 0;
                int taken = Math.min(
                    count,
                    stack.getTagCompound()
                        .getInteger("stock"));
                if (taken > 0) store.add(material, taken);
                if (!simulate) stack.getTagCompound()
                    .setInteger("stock", 6 - taken);
                return taken;
            }
        });
        IItemSource source = IItemSource.fromPlayer(player);
        assertEquals(6, count(source.take(stack -> stack.getItem() == material.getItem(), true, 7)));
        assertEquals(
            6,
            ToolBagContents.read(bag)
                .get(0)
                .getTagCompound()
                .getInteger("stock"));
        assertEquals(4, count(source.take(stack -> stack.getItem() == material.getItem(), false, 4)));
        assertEquals(
            2,
            ToolBagContents.read(bag)
                .get(0)
                .getTagCompound()
                .getInteger("stock"));
    }

    private static ItemStack bag(ItemStack... items) {
        ItemStack bag = ToolBagTestItems.bag();
        ToolBagContents contents = new ToolBagContents();
        for (int slot = 0; slot < items.length; slot++) contents.set(slot, items[slot].copy());
        contents.write(bag);
        return bag;
    }

    private static void setDiamond(Item item) throws ReflectiveOperationException {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field instance = allocator.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        Object unsafe = instance.get(null);
        Field diamond = Items.class.getDeclaredField("diamond");
        Object base = allocator.getMethod("staticFieldBase", Field.class)
            .invoke(unsafe, diamond);
        long offset = (Long) allocator.getMethod("staticFieldOffset", Field.class)
            .invoke(unsafe, diamond);
        allocator.getMethod("putObject", Object.class, long.class, Object.class)
            .invoke(unsafe, base, offset, item);
    }

    private static ItemStack request(ItemStack stack, int count) {
        ItemStack request = stack.copy();
        request.stackSize = count;
        return request;
    }

    private static int count(Map<ItemStack, Integer> items) {
        return items.values()
            .stream()
            .mapToInt(Integer::intValue)
            .sum();
    }
}
