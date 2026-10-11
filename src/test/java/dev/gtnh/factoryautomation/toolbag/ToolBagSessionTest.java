package dev.gtnh.factoryautomation.toolbag;

import static org.junit.Assert.*;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class ToolBagSessionTest {

    private static ItemStack bagWith(ItemStack... items) {
        ItemStack bag = ToolBagTestItems.bag();
        ToolBagContents contents = new ToolBagContents();
        for (int i = 0; i < items.length; i++) contents.set(i, items[i]);
        contents.write(bag);
        return bag;
    }

    @Test
    public void fullBagRetainsAllFiftyFourOrdinaryStacksAndTheirLimitsAfterSaving() {
        ItemStack bag = ToolBagTestItems.bag();
        ToolBagContents contents = new ToolBagContents();
        for (int i = 0; i < 54; i++) contents.set(i, ToolBagTestItems.ordinary(64));
        contents.write(bag);
        ItemStack saved = ItemStack.loadItemStackFromNBT(bag.writeToNBT(new NBTTagCompound()));
        assertEquals(ToolBagContents.identity(bag), ToolBagContents.identity(saved));
        assertEquals(
            54,
            ToolBagContents.read(saved)
                .occupied());
        for (int i = 0; i < 54; i++) assertEquals(
            64,
            ToolBagContents.read(saved)
                .get(i).stackSize);
    }

    @Test
    public void equippedItemIsTheOriginalNativeItemAndExistsOutsideStorageOnlyOnce() {
        ItemStack source = ToolBagTestItems.tool();
        source.setTagCompound(new NBTTagCompound());
        source.getTagCompound()
            .setLong("charge", 99123);
        ToolBagSession session = new ToolBagSession(bagWith(source), 3);
        ItemStack active = session.select(0, null);
        assertSame(source.getItem(), active.getItem());
        assertTrue(session.owns(active));
        assertNull(
            ToolBagContents.read(session.bag)
                .get(0));
        assertEquals(
            99123,
            active.getTagCompound()
                .getLong("charge"));
        assertEquals(
            0,
            ToolBagContents.read(session.bag)
                .occupied());
    }

    @Test
    public void switchingPreservesActualDurabilityChargeAndCustomSettings() {
        ItemStack tool = ToolBagTestItems.tool();
        ToolBagSession session = new ToolBagSession(bagWith(tool, ToolBagTestItems.ordinary(12)), 0);
        ItemStack active = session.select(0, null);
        active.setItemDamage(37);
        active.getTagCompound()
            .setLong("charge", 400);
        active.getTagCompound()
            .setString("network", "生产网络");
        ItemStack next = session.select(1, active);
        ItemStack stored = ToolBagContents.read(session.bag)
            .get(0);
        assertEquals(37, stored.getItemDamage());
        assertEquals(
            400,
            stored.getTagCompound()
                .getLong("charge"));
        assertEquals(
            "生产网络",
            stored.getTagCompound()
                .getString("network"));
        assertFalse(ToolBagSession.isEquipped(stored));
        assertEquals(12, next.stackSize);
    }

    @Test
    public void partiallyConsumedBlocksReturnOnlyTheirRemainingCount() {
        ToolBagSession session = new ToolBagSession(bagWith(ToolBagTestItems.ordinary(64)), 2);
        ItemStack active = session.select(0, null);
        active.stackSize = 17;
        ItemStack bag = session.finish(active);
        ItemStack remaining = ToolBagContents.read(bag)
            .get(0);
        assertEquals(17, remaining.stackSize);
        assertFalse(remaining.hasTagCompound());
    }

    @Test
    public void usedUpOrBrokenItemRestoresBagWithoutResurrectingTheItem() {
        ToolBagSession session = new ToolBagSession(bagWith(ToolBagTestItems.tool(), ToolBagTestItems.ordinary(19)), 2);
        session.select(0, null);
        ItemStack bag = session.finish(null);
        assertNull(
            ToolBagContents.read(bag)
                .get(0));
        assertEquals(
            19,
            ToolBagContents.read(bag)
                .get(1).stackSize);
    }

    @Test
    public void returnedBucketReplacesConsumedContainerAndKeepsOtherContents() {
        ToolBagSession session = new ToolBagSession(bagWith(ToolBagTestItems.ordinary(1), ToolBagTestItems.tool()), 1);
        session.select(0, null);
        ItemStack bucket = ToolBagTestItems.ordinary(1);
        ItemStack restored = session.finish(bucket);
        assertSame(
            bucket.getItem(),
            ToolBagContents.read(restored)
                .get(0)
                .getItem());
        assertNotNull(
            ToolBagContents.read(restored)
                .get(1));
    }

    @Test
    public void quickDropRejoinsSplitStackAndDropsTheWholeBag() {
        ToolBagSession session = new ToolBagSession(bagWith(ToolBagTestItems.ordinary(64)), 5);
        ItemStack remaining = session.select(0, null);
        ItemStack dropped = remaining.splitStack(1);
        ItemStack bag = session.finishDropped(dropped, remaining);
        assertEquals(
            64,
            ToolBagContents.read(bag)
                .get(0).stackSize);
        assertFalse(
            ToolBagSession.isEquipped(
                ToolBagContents.read(bag)
                    .get(0)));
    }

    @Test
    public void controlDropKeepsTheEntireSelectedStack() {
        ToolBagSession session = new ToolBagSession(bagWith(ToolBagTestItems.ordinary(23)), 5);
        ItemStack dropped = session.select(0, null);
        assertEquals(
            23,
            ToolBagContents.read(session.finishDropped(dropped, null))
                .get(0).stackSize);
    }

    @Test
    public void savedActiveSessionAndRealInventoryStackResumeWithoutASecondCopy() {
        ToolBagSession original = new ToolBagSession(bagWith(ToolBagTestItems.tool(), ToolBagTestItems.ordinary(8)), 7);
        ItemStack held = original.select(0, null);
        held.setItemDamage(44);
        ToolBagSession reloaded = ToolBagSession.read(
            (NBTTagCompound) original.write()
                .copy());
        ItemStack savedHeld = ItemStack.loadItemStackFromNBT(held.writeToNBT(new NBTTagCompound()));
        assertNotNull(reloaded);
        assertTrue(reloaded.owns(savedHeld));
        assertEquals(
            1,
            ToolBagContents.read(reloaded.bag)
                .occupied());
        ItemStack bag = reloaded.finish(savedHeld);
        assertEquals(
            2,
            ToolBagContents.read(bag)
                .occupied());
        assertEquals(
            44,
            ToolBagContents.read(bag)
                .get(0)
                .getItemDamage());
    }

    @Test
    public void selectingMissingOrInvalidSlotKeepsCurrentItemAndContents() {
        ToolBagSession session = new ToolBagSession(bagWith(ToolBagTestItems.tool()), 0);
        ItemStack active = session.select(0, null);
        int revision = ToolBagContents.revision(session.bag);
        assertNull(session.select(53, active));
        assertNull(session.select(54, active));
        assertNull(session.select(-2, active));
        assertSame(active, session.select(0, active));
        assertEquals(revision, ToolBagContents.revision(session.bag));
        assertTrue(session.owns(active));
    }

    @Test
    public void nestingBagsOrStoringAnEquippedItemIsRejected() {
        ItemStack bag = ToolBagTestItems.bag();
        assertFalse(ToolBagContents.mayStore(bag));
        ToolBagSession session = new ToolBagSession(bagWith(ToolBagTestItems.ordinary(5)), 0);
        assertFalse(ToolBagContents.mayStore(session.select(0, null)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void nonStackableToolsCannotBeStoredAsAStackOfTwo() {
        ItemStack tool = ToolBagTestItems.tool();
        tool.stackSize = 2;
        new ToolBagContents().set(0, tool);
    }

    @Test
    public void corruptSessionCannotClaimAnotherPlayerSlotOrInvalidSelection() {
        ToolBagSession session = new ToolBagSession(bagWith(ToolBagTestItems.tool()), 0);
        session.select(0, null);
        NBTTagCompound tag = session.write();
        tag.setInteger("playerSlot", 90);
        assertNull(ToolBagSession.read(tag));
        tag.setInteger("playerSlot", 0);
        tag.setInteger("selectedSlot", 54);
        assertNull(ToolBagSession.read(tag));
    }
}
