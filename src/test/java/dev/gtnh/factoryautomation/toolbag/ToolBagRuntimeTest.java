package dev.gtnh.factoryautomation.toolbag;

import static org.junit.Assert.*;

import java.lang.reflect.Field;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldServer;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import dev.gtnh.factoryautomation.gui.ContainerToolBag;

public class ToolBagRuntimeTest {

    @BeforeClass
    public static void initializeHeadlessPlayer() throws ReflectiveOperationException {
        ToolBagTestItems.initializeVanillaHelper();
    }

    @After
    public void clear() {
        ToolBagRuntime.clear();
    }

    @Test
    public void clickingEquippedSlotRepacksBeforeAnyVanillaInventoryOperation() throws Exception {
        EntityPlayer player = player();
        equip(player, 2, 31);
        Container container = container(player);
        ToolBagRuntime.beforeSlotClick(container, 2, 0, 0, player);
        assertTrue(ToolBagContents.isBag(player.inventory.getStackInSlot(2)));
        assertEquals(
            31,
            ToolBagContents.read(player.inventory.getStackInSlot(2))
                .get(0).stackSize);
        assertNull(ToolBagRuntime.session(player));
    }

    @Test
    public void shiftClickHotbarSwapAndCollectAllCannotSplitOutTheActiveItem() throws Exception {
        for (int mode : new int[] { 1, 2, 3, 4, 6 }) {
            EntityPlayer player = player();
            equip(player, 2, 14);
            Container container = container(player);
            ToolBagRuntime.beforeSlotClick(container, mode == 2 || mode == 6 ? 10 : 2, 2, mode, player);
            assertTrue(ToolBagContents.isBag(player.inventory.getStackInSlot(2)));
            assertEquals(
                14,
                ToolBagContents.read(player.inventory.getStackInSlot(2))
                    .get(0).stackSize);
        }
    }

    @Test
    public void clickingAnotherSlotDoesNotInterruptActiveTool() throws Exception {
        EntityPlayer player = player();
        equip(player, 2, 14);
        ToolBagRuntime.beforeSlotClick(container(player), 10, 0, 0, player);
        assertTrue(ToolBagSession.isEquipped(player.inventory.getStackInSlot(2)));
        assertNotNull(ToolBagRuntime.session(player));
    }

    @Test
    public void externalMoveRestoresAtTheActualNewSlotAndKeepsUnrelatedItem() throws Exception {
        EntityPlayer player = player();
        equip(player, 2, 14);
        ItemStack unrelated = ToolBagTestItems.ordinary(9);
        player.inventory.setInventorySlotContents(20, player.inventory.getStackInSlot(2));
        player.inventory.setInventorySlotContents(2, unrelated);
        ToolBagRuntime.restore(player);
        assertSame(unrelated, player.inventory.getStackInSlot(2));
        assertTrue(ToolBagContents.isBag(player.inventory.getStackInSlot(20)));
        assertEquals(
            14,
            ToolBagContents.read(player.inventory.getStackInSlot(20))
                .get(0).stackSize);
    }

    @Test
    public void recoveryFromExternalContainerPreservesBothSelectedAndDisplacedStacks() throws Exception {
        EntityPlayer player = player();
        equip(player, 2, 14);
        InventoryBasic chest = new InventoryBasic("test", true, 1);
        chest.setInventorySlotContents(0, player.inventory.getStackInSlot(2));
        ItemStack unrelated = ToolBagTestItems.ordinary(9);
        player.inventory.setInventorySlotContents(2, unrelated);
        player.openContainer = container(player);
        ((BagContainer) player.openContainer).add(new Slot(chest, 0, 0, 0));
        ToolBagRuntime.restore(player);
        assertNull(chest.getStackInSlot(0));
        assertTrue(ToolBagContents.isBag(player.inventory.getStackInSlot(2)));
        assertEquals(
            14,
            ToolBagContents.read(player.inventory.getStackInSlot(2))
                .get(0).stackSize);
        assertSame(
            unrelated.getItem(),
            player.inventory.getStackInSlot(0)
                .getItem());
        assertEquals(9, player.inventory.getStackInSlot(0).stackSize);
    }

    @Test
    public void destroyedItemRestoresRemainingBagAndRepeatedRestoreDoesNotDuplicateIt() throws Exception {
        EntityPlayer player = player();
        equip(player, 2, 14);
        player.inventory.setInventorySlotContents(2, null);
        ToolBagRuntime.restore(player);
        ItemStack bag = player.inventory.getStackInSlot(2);
        assertTrue(ToolBagContents.isBag(bag));
        assertNull(
            ToolBagContents.read(bag)
                .get(0));
        ToolBagRuntime.restore(player);
        assertSame(bag, player.inventory.getStackInSlot(2));
    }

    @Test
    public void storageShiftTransfersRespectLimitsAndCannotMoveTheBag() throws Exception {
        EntityPlayer player = player();
        player.inventory.setInventorySlotContents(2, ToolBagTestItems.bag());
        player.inventory.setInventorySlotContents(10, ToolBagTestItems.ordinary(64));
        ContainerToolBag container = new ContainerToolBag(player, 2);
        assertNotNull(container.transferStackInSlot(player, 55));
        assertNull(player.inventory.getStackInSlot(10));
        ItemStack bag = player.inventory.getStackInSlot(2);
        assertEquals(
            64,
            ToolBagContents.read(bag)
                .get(0).stackSize);
        assertNull(container.transferStackInSlot(player, 83));
        assertNull(container.slotClick(0, 2, 2, player));
        assertSame(bag, player.inventory.getStackInSlot(2));
        assertNotNull(container.transferStackInSlot(player, 0));
        assertNull(
            ToolBagContents.read(bag)
                .get(0));
    }

    @Test
    public void storageCannotNestBagsAndSurvivesVanillaPostRightClickCopy() throws Exception {
        EntityPlayer player = player();
        ItemStack bag = ToolBagTestItems.bag();
        player.inventory.setInventorySlotContents(2, bag);
        ContainerToolBag container = new ContainerToolBag(player, 2);
        player.inventory.setInventorySlotContents(2, bag.copy());
        assertTrue(container.canInteractWith(player));
        player.inventory.setInventorySlotContents(10, ToolBagTestItems.bag());
        assertFalse(
            container.getSlot(0)
                .isItemValid(player.inventory.getStackInSlot(10)));
        assertNull(container.transferStackInSlot(player, 55));
        assertTrue(ToolBagContents.isBag(player.inventory.getStackInSlot(10)));
        container.getSlot(0)
            .putStack(ToolBagTestItems.ordinary(5));
        assertEquals(
            5,
            ToolBagContents.read(player.inventory.getStackInSlot(2))
                .get(0).stackSize);
        player.inventory.setInventorySlotContents(2, ToolBagTestItems.bag());
        assertFalse(container.canInteractWith(player));
    }

    private static void equip(EntityPlayer player, int slot, int count) {
        ItemStack bag = ToolBagTestItems.bag();
        ToolBagContents contents = new ToolBagContents();
        contents.set(0, ToolBagTestItems.ordinary(count));
        contents.write(bag);
        ToolBagSession session = new ToolBagSession(bag, slot);
        player.inventory.setInventorySlotContents(slot, session.select(0, null));
        player.inventory.currentItem = slot;
        ToolBagRuntime.applySnapshot(player, session);
    }

    private static Container container(EntityPlayer player) {
        BagContainer container = new BagContainer();
        for (int i = 0; i < 36; i++) container.add(new Slot(player.inventory, i, 0, 0));
        return container;
    }

    private static final class BagContainer extends Container {

        public void add(Slot slot) {
            addSlotToContainer(slot);
        }

        @Override
        public boolean canInteractWith(EntityPlayer owner) {
            return true;
        }
    }

    private static EntityPlayer player() throws Exception {
        EntityPlayer player = allocate(BagPlayer.class);
        player.inventory = new InventoryPlayer(player);
        player.capabilities = new PlayerCapabilities();
        player.worldObj = allocate(WorldServer.class);
        return player;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field field = allocator.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(
            allocator.getMethod("allocateInstance", Class.class)
                .invoke(field.get(null), type));
    }

    private static final class BagPlayer extends EntityPlayer {

        private BagPlayer() {
            super(null, null);
        }

        @Override
        public void addChatMessage(IChatComponent message) {}

        @Override
        public ChunkCoordinates getPlayerCoordinates() {
            return new ChunkCoordinates(0, 64, 0);
        }

        @Override
        public boolean canCommandSenderUseCommand(int level, String command) {
            return false;
        }
    }
}
