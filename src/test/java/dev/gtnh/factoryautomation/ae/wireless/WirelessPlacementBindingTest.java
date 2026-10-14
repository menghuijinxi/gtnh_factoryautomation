package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.io.File;
import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.config.Configuration;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.gtnewhorizon.gtnhlib.keybind.SyncedKeybind;

import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.MemoryCardMessages;
import cpw.mods.fml.relauncher.FMLInjectionData;
import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;
import dev.gtnh.factoryautomation.toolbag.ToolBagSession;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class WirelessPlacementBindingTest {

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private final WirelessNetworkData data = new WirelessNetworkData("placement_test");
    private final NetworkDirectory.Entry network = data.directory()
        .create(UUID.randomUUID());
    private Field minecraftHome;
    private Object originalHome;
    private static Object previousLeftControl;
    private static Object previousRightControl;

    @BeforeClass
    public static void initializeBagFixtures() throws ReflectiveOperationException {
        ToolBagTestItems.initializeVanillaHelper();
        Field left = field(WirelessPlacementBinding.class, "leftControl");
        Field right = field(WirelessPlacementBinding.class, "rightControl");
        previousLeftControl = left.get(null);
        previousRightControl = right.get(null);
        left.set(null, syncedControl());
        right.set(null, syncedControl());
    }

    @AfterClass
    public static void restoreSyncedControls() throws ReflectiveOperationException {
        field(WirelessPlacementBinding.class, "leftControl").set(null, previousLeftControl);
        field(WirelessPlacementBinding.class, "rightControl").set(null, previousRightControl);
    }

    private static SyncedKeybind syncedControl() throws ReflectiveOperationException {
        // Bypass only the constructor's launcher-side detection. Exercise the real server mapping and packet
        // activation.
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Object unsafe = field(allocator, "theUnsafe").get(null);
        SyncedKeybind key = (SyncedKeybind) allocator.getMethod("allocateInstance", Class.class)
            .invoke(unsafe, SyncedKeybind.class);
        field(SyncedKeybind.class, "serverMapping").set(key, new WeakHashMap<>());
        field(SyncedKeybind.class, "playerListeners").set(key, new WeakHashMap<>());
        field(SyncedKeybind.class, "globalListeners").set(key, new HashSet<>());
        return key;
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Before
    public void enableBinding() throws ReflectiveOperationException {
        // Forge's file-based configuration constructor needs the launcher-provided game directory.
        minecraftHome = FMLInjectionData.class.getDeclaredField("minecraftHome");
        minecraftHome.setAccessible(true);
        originalHome = minecraftHome.get(null);
        minecraftHome.set(null, temporary.getRoot());
        WirelessPlacementBinding.configure(new Configuration());
        WirelessPlacementBinding.clear();
    }

    @After
    public void resetBinding() throws ReflectiveOperationException {
        WirelessPlacementBinding.configure(new Configuration());
        WirelessPlacementBinding.clear();
        ToolBagRuntime.clear();
        minecraftHome.set(null, originalHome);
    }

    @Test
    public void hotbarComesBeforeBackpackRegardlessOfSelectedSlotAndCardsAreReadOnly() {
        ItemStack[] carried = new ItemStack[36];
        carried[0] = new ItemStack(new Item());
        carried[4] = card(network);
        carried[8] = card(
            data.directory()
                .create(network.owner));
        carried[9] = card(
            data.directory()
                .create(network.owner));
        NBTTagCompound original = (NBTTagCompound) carried[4].getTagCompound()
            .copy();
        assertSame(carried[4], WirelessPlacementBinding.firstCard(carried));
        assertEquals(network.id, selectedNetwork(carried));
        assertEquals(original, carried[4].getTagCompound());
        assertEquals(1, carried[4].stackSize);
    }

    @Test
    public void backpackCardsAreUsedWhenHotbarHasNoneAndAbsentCardDoesNothing() {
        ItemStack[] carried = new ItemStack[36];
        assertNull(selectedNetwork(carried));
        carried[8] = new ItemStack(new Item()); // A terminal or container is not itself a memory card.
        carried[35] = card(network);
        assertEquals(network.id, selectedNetwork(carried));
        carried[9] = card(
            data.directory()
                .create(network.owner));
        assertSame(carried[9], WirelessPlacementBinding.firstCard(carried));
    }

    @Test
    public void invalidFirstCardNeverFallsBackToLaterValidCard() {
        ItemStack[] carried = new ItemStack[36];
        carried[1] = new ItemStack(new MemoryCard());
        carried[2] = card(network);
        assertNull(selectedNetwork(carried));
        carried[1] = card(network);
        carried[1].getTagCompound()
            .setString("settings", "other_machine");
        assertNull(selectedNetwork(carried));
        carried[1] = card(network);
        carried[1].getTagCompound()
            .setString("network", "corrupt");
        assertNull(selectedNetwork(carried));
    }

    @Test
    public void crossWorldMissingAndUnauthorizedNetworksCannotBind() {
        ItemStack stack = card(network);
        assertNull(WirelessMemoryCards.readNetwork(stack, new WirelessNetworkData("other_world"), entry -> true));
        assertNull(WirelessMemoryCards.readNetwork(stack, data, entry -> false));
        stack.getTagCompound()
            .setString("world", "corrupt");
        assertNull(WirelessMemoryCards.readNetwork(stack, data, entry -> true));
        stack = card(network);
        assertTrue(
            data.directory()
                .delete(network.id));
        assertNull(WirelessMemoryCards.readNetwork(stack, data, entry -> true));
    }

    @Test
    public void renamedNetworkUsesStableIdentityInsteadOfOutdatedDisplayedNumber() {
        ItemStack stack = card(network);
        int oldNumber = network.number;
        assertTrue(
            data.directory()
                .rename(network.id, 42, "新编号"));
        assertEquals(
            oldNumber,
            stack.getTagCompound()
                .getInteger("number"));
        assertEquals(network.id, WirelessMemoryCards.readNetwork(stack, data, entry -> true));
    }

    @Test
    public void emptyStacksAreIgnoredAndOtherItemInventoriesAreNotSearched() {
        ItemStack[] carried = new ItemStack[36];
        carried[0] = card(network);
        carried[0].stackSize = 0;
        carried[1] = new ItemStack(new Item());
        carried[1].setTagCompound(
            (NBTTagCompound) card(network).getTagCompound()
                .copy());
        assertNull(selectedNetwork(carried));
    }

    @Test
    public void cardStoredInToolBagBindsWithoutSelectingOrConsumingIt() throws Exception {
        EntityPlayer player = ToolBagTestItems.player();
        ItemStack bag = bag(card(network));
        player.inventory.setInventorySlotContents(12, bag);
        NBTTagCompound original = (NBTTagCompound) bag.getTagCompound()
            .copy();
        assertEquals(network.id, selectedNetwork(player));
        assertEquals(original, bag.getTagCompound());
        assertEquals(
            1,
            ToolBagContents.read(bag)
                .get(0).stackSize);
    }

    @Test
    public void everyLooseCardKeepsPriorityOverCardsInEarlierToolBagSlots() throws Exception {
        EntityPlayer player = ToolBagTestItems.player();
        NetworkDirectory.Entry other = data.directory()
            .create(network.owner);
        player.inventory.setInventorySlotContents(0, bag(card(network)));
        player.inventory.setInventorySlotContents(35, card(other));
        assertEquals(other.id, selectedNetwork(player));
        player.inventory.setInventorySlotContents(35, new ItemStack(new MemoryCard()));
        assertNull(selectedNetwork(player));
    }

    @Test
    public void storedCardsFollowBagAndInternalSlotOrderWithoutFallingBackFromInvalidFirstCard() throws Exception {
        EntityPlayer player = ToolBagTestItems.player();
        NetworkDirectory.Entry other = data.directory()
            .create(network.owner);
        player.inventory.setInventorySlotContents(30, bag(card(other)));
        ItemStack first = bag(ToolBagTestItems.ordinary(5), card(network), card(other));
        player.inventory.setInventorySlotContents(8, first);
        assertEquals(network.id, selectedNetwork(player));
        ToolBagContents contents = ToolBagContents.read(first);
        contents.set(0, new ItemStack(ToolBagTestItems.register(new MemoryCard())));
        contents.write(first);
        assertNull(selectedNetwork(player));
        contents.set(0, card(network));
        contents.get(0)
            .getTagCompound()
            .setString("world", "other-world");
        contents.write(first);
        assertNull(selectedNetwork(player));
    }

    @Test
    public void activeBagCardIsFoundWhileItsSelectedBlockOccupiesTheHotbar() throws Exception {
        EntityPlayer player = ToolBagTestItems.player();
        ItemStack bag = bag(ToolBagTestItems.ordinary(5), card(network));
        ToolBagSession session = new ToolBagSession(bag, 2);
        ItemStack selected = session.select(0, null);
        player.inventory.setInventorySlotContents(2, selected);
        ToolBagRuntime.applySnapshot(player, session);
        assertEquals(network.id, selectedNetwork(player));
        assertSame(selected, player.inventory.getStackInSlot(2));
        assertEquals(5, selected.stackSize);
    }

    @Test
    public void eitherControlKeySkipsLooseAndBagCardsOnlyForThePressingPlayer() throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        EntityPlayerMP teammate = ToolBagTestItems.player();
        player.setEntityId(101);
        teammate.setEntityId(102);
        ItemStack loose = card(network);
        ItemStack bag = bag(card(network));
        player.inventory.setInventorySlotContents(5, loose);
        player.inventory.setInventorySlotContents(12, bag);
        teammate.inventory.setInventorySlotContents(3, card(network));
        NBTTagCompound original = (NBTTagCompound) bag.getTagCompound()
            .copy();
        for (String key : new String[] { "leftControl", "rightControl" }) {
            player.inventory.setInventorySlotContents(5, loose);
            assertSame(loose, WirelessPlacementBinding.placementCard(player));
            control(key, player, true);
            assertNull(WirelessPlacementBinding.placementCard(player));
            assertNotNull(WirelessPlacementBinding.placementCard(teammate));
            player.inventory.setInventorySlotContents(5, null);
            assertNull(WirelessPlacementBinding.placementCard(player));
            // Holding Ctrl skips automatic placement binding, not explicit memory-card use or normal scanning.
            assertNotNull(WirelessPlacementBinding.firstCard(player));
            control(key, player, false);
            assertNotNull(WirelessPlacementBinding.placementCard(player));
        }
        assertEquals(original, bag.getTagCompound());
        assertEquals(1, loose.stackSize);
    }

    @Test
    public void controlPlacementDoesNotEvenReadTheCarriedInventory() throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        control("leftControl", player, true);
        try {
            player.inventory = null; // Any inventory/card scan would fail here.
            assertNull(WirelessPlacementBinding.placementCard(player));
        } finally {
            control("leftControl", player, false);
        }
    }

    private static void control(String key, EntityPlayerMP player, boolean down) throws Exception {
        Field field = WirelessPlacementBinding.class.getDeclaredField(key);
        field.setAccessible(true);
        java.lang.reflect.Method activate = SyncedKeybind.class
            .getDeclaredMethod("serverActivate", boolean.class, EntityPlayerMP.class);
        activate.setAccessible(true);
        activate.invoke(field.get(null), down, player);
    }

    @Test
    public void disabledPlacementBindingDoesNotSearchToolBags() throws Exception {
        EntityPlayer player = ToolBagTestItems.player();
        player.inventory.setInventorySlotContents(4, bag(card(network)));
        Configuration config = new Configuration();
        config.get("behavior", "autoBindFromFirstMemoryCard", true)
            .set(false);
        WirelessPlacementBinding.configure(config);
        assertNull(selectedNetwork(player));
    }

    @Test
    public void configDefaultsToEnabledAndPersistsExplicitDisableAlongsideExistingRegistration() throws Exception {
        File file = new File(temporary.getRoot(), "factoryautomation-wireless.cfg");
        Configuration config = new Configuration(file);
        config.load();
        config.get("registration", "firstMetaTileId", 31900)
            .set(31800);
        WirelessPlacementBinding.configure(config);
        assertTrue(
            config.get("behavior", "autoBindFromFirstMemoryCard", false)
                .getBoolean());
        ItemStack[] carried = { card(network) };
        assertEquals(network.id, selectedNetwork(carried));
        config.get("behavior", "autoBindFromFirstMemoryCard", true)
            .set(false);
        config.save();
        Configuration loaded = new Configuration(file);
        loaded.load();
        WirelessPlacementBinding.configure(loaded);
        assertNull(selectedNetwork(carried));
        assertEquals(
            31800,
            loaded.get("registration", "firstMetaTileId", 31900)
                .getInt());
    }

    private UUID selectedNetwork(ItemStack[] carried) {
        return WirelessMemoryCards.readNetwork(WirelessPlacementBinding.firstCard(carried), data, entry -> true);
    }

    private UUID selectedNetwork(EntityPlayer player) {
        return WirelessMemoryCards.readNetwork(WirelessPlacementBinding.firstCard(player), data, entry -> true);
    }

    private static ItemStack bag(ItemStack... items) {
        ItemStack bag = ToolBagTestItems.bag();
        ToolBagContents contents = new ToolBagContents();
        for (int slot = 0; slot < items.length; slot++) contents.set(slot, items[slot]);
        contents.write(bag);
        return bag;
    }

    private ItemStack card(NetworkDirectory.Entry entry) {
        ItemStack stack = new ItemStack(ToolBagTestItems.register(new MemoryCard()));
        ((IMemoryCard) stack.getItem())
            .setMemoryCardContents(stack, WirelessCardData.SETTINGS, WirelessCardData.save(data.worldId(), entry));
        return stack;
    }

    private static final class MemoryCard extends Item implements IMemoryCard {

        @Override
        public void setMemoryCardContents(ItemStack stack, String settings, NBTTagCompound tag) {
            tag.setString("settings", settings);
            stack.setTagCompound(tag);
        }

        @Override
        public String getSettingsName(ItemStack stack) {
            return getData(stack).getString("settings");
        }

        @Override
        public NBTTagCompound getData(ItemStack stack) {
            return stack.hasTagCompound() ? stack.getTagCompound() : new NBTTagCompound();
        }

        @Override
        public void notifyUser(EntityPlayer player, MemoryCardMessages message) {}
    }
}
