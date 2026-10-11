package dev.gtnh.factoryautomation.toolbag;

import static org.junit.Assert.*;

import net.minecraft.item.ItemStack;

import org.junit.Test;

public class ToolBagWheelTest {

    @Test
    public void wheelUsesRealStorageSlotIdsAndSkipsEmptySlots() {
        ItemStack[] stacks = new ItemStack[54];
        stacks[2] = ToolBagTestItems.ordinary(1);
        stacks[37] = ToolBagTestItems.ordinary(1);
        stacks[53] = ToolBagTestItems.ordinary(1);
        ToolBagWheel wheel = new ToolBagWheel(stacks);
        assertEquals(3, wheel.count());
        assertEquals(2, wheel.hover(0, -80, 26));
        assertEquals(37, wheel.hover(80, 50, 26));
        assertEquals(53, wheel.hover(-80, 50, 26));
    }

    @Test
    public void allFiftyFourItemsRemainReachableAcrossFiveLoopingPages() {
        ItemStack[] stacks = new ItemStack[54];
        for (int i = 0; i < stacks.length; i++) stacks[i] = ToolBagTestItems.ordinary(1);
        ToolBagWheel wheel = new ToolBagWheel(stacks);
        assertEquals(5, wheel.pageCount());
        wheel.turn(-1);
        assertEquals(4, wheel.page());
        assertEquals(6, wheel.count());
        assertEquals(53, wheel.slot(5));
        wheel.turn(1);
        assertEquals(0, wheel.page());
        boolean[] reached = new boolean[54];
        for (int page = 0; page < wheel.pageCount(); page++) {
            for (int i = 0; i < wheel.count(); i++) reached[wheel.slot(i)] = true;
            wheel.turn(1);
        }
        for (boolean value : reached) assertTrue(value);
    }

    @Test
    public void pointerDirectionSelectsItemEvenPastTheOuterRing() {
        ItemStack[] stacks = { ToolBagTestItems.ordinary(1), ToolBagTestItems.ordinary(1), ToolBagTestItems.ordinary(1),
            ToolBagTestItems.ordinary(1) };
        ToolBagWheel wheel = new ToolBagWheel(stacks);
        assertEquals(0, wheel.hover(0, -900, 26));
        assertEquals(1, wheel.hover(900, 0, 26));
        assertEquals(2, wheel.hover(0, 900, 26));
        assertEquals(3, wheel.hover(-900, 0, 26));
        assertEquals(ToolBagWheel.CENTER, wheel.hover(5, 5, 26));
    }

    @Test
    public void emptyBagHasNoPhantomSelectableItem() {
        ToolBagWheel wheel = new ToolBagWheel(new ItemStack[54]);
        assertEquals(1, wheel.pageCount());
        assertEquals(ToolBagWheel.NONE, wheel.hover(0, -100, 26));
        assertEquals(ToolBagWheel.CENTER, wheel.hover(0, 0, 26));
        wheel.turn(-1);
        assertEquals(0, wheel.page());
    }
}
