package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.util.Collections;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.BeforeClass;
import org.junit.Test;

import com.gtnewhorizon.structurelib.structure.IItemSource;

import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.factoryautomation.upgrade.MaterialSimulation;

public class BlueprintMaterialsTest {

    @BeforeClass
    public static void setup() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
    }

    @Test
    public void blockAndContainedItemOfTheSameKindShareOneRequirement() {
        ItemStack item = ToolBagTestItems.ordinary(1);
        BlueprintBill bill = new BlueprintBill();
        bill.add(item, 2);
        bill.add(item, 3);
        bill.query((predicate, simulate, count) -> Collections.singletonMap(item, 4), false);
        assertEquals(1, bill.entries.size());
        assertEquals(5, bill.entries.get(0).required);
        assertEquals(1, bill.missing());
        assertFalse(bill.sufficient());
    }

    @Test
    public void sharedAeViewsCannotTurnOneHatchIntoTwoOrFiftyGlassIntoSeventyTwo() {
        for (int[] counts : new int[][] { { 1, 2 }, { 50, 72 } }) {
            ItemStack item = ToolBagTestItems.ordinary(1);
            Object network = new Object();
            IItemSource source = (predicate, simulate, count) -> {
                long available = MaterialSimulation
                    .extract(network, item, count, request -> Math.min(request, counts[0]));
                available += MaterialSimulation
                    .extract(network, item, count - available, request -> Math.min(request, counts[0]));
                return Collections.singletonMap(item, (int) available);
            };
            BlueprintBill bill = new BlueprintBill();
            bill.add(item, counts[1]);
            bill.query(source, false);
            assertEquals(counts[0], bill.entries.get(0).available);
            assertFalse(bill.sufficient());
        }
    }

    @Test
    public void creativeNeverQueriesTheMaterialProvider() {
        BlueprintBill bill = new BlueprintBill();
        bill.add(ToolBagTestItems.ordinary(1), 12);
        bill.query((predicate, simulate, count) -> {
            fail("Creative must not access storage");
            return Collections.emptyMap();
        }, true);
        assertTrue(bill.sufficient());
    }

    @Test
    public void matchingExistingItemsOnlyRequireTheMissingAmountAndReturnExcess() {
        ItemStack lens = ToolBagTestItems.ordinary(1);
        BlueprintBill needed = new BlueprintBill();
        BlueprintBill returned = new BlueprintBill();
        BlueprintReconciliation.compare(inventory(lens, 8, 0), inventory(lens, 3, 0), needed, returned);
        assertEquals(5, needed.entries.get(0).required);
        assertTrue(returned.entries.isEmpty());
        needed = new BlueprintBill();
        returned = new BlueprintBill();
        BlueprintReconciliation.compare(inventory(lens, 3, 0), inventory(lens, 8, 0), needed, returned);
        assertTrue(needed.entries.isEmpty());
        assertEquals(5, returned.entries.get(0).required);
    }

    @Test
    public void mismatchedNbtAndExtraExpansionSlotsAreReturnedWithoutCredit() {
        ItemStack mold = ToolBagTestItems.ordinary(1);
        ItemStack other = mold.copy();
        other.setTagCompound(new NBTTagCompound());
        other.getTagCompound()
            .setString("shape", "other");
        BlueprintBill needed = new BlueprintBill();
        BlueprintBill returned = new BlueprintBill();
        BlueprintReconciliation.compare(inventory(mold, 1, 0), inventory(other, 2, 0), needed, returned);
        assertEquals(1, needed.entries.get(0).required);
        assertEquals(2, returned.entries.get(0).required);
        needed = new BlueprintBill();
        returned = new BlueprintBill();
        BlueprintReconciliation.compare(new NBTTagCompound(), inventory(mold, 4, 100), needed, returned);
        assertTrue(needed.entries.isEmpty());
        assertEquals(4, returned.entries.get(0).required);
    }

    private static NBTTagCompound inventory(ItemStack item, int count, int index) {
        ItemStack copy = item.copy();
        copy.stackSize = count;
        NBTTagCompound slot = new NBTTagCompound();
        slot.setInteger("slot", index);
        slot.setTag("item", BlueprintState.writeItem(copy));
        NBTTagList slots = new NBTTagList();
        slots.appendTag(slot);
        NBTTagCompound group = new NBTTagCompound();
        group.setString("name", "main");
        group.setTag("slots", slots);
        NBTTagList groups = new NBTTagList();
        groups.appendTag(group);
        NBTTagCompound settings = new NBTTagCompound();
        settings.setTag("inventories", groups);
        return settings;
    }

    @Test
    public void changingMultipartSideRequiresNewPartAndRetainsOnlyMatchingSlotContents() {
        ItemStack cable = ToolBagTestItems.ordinary(1), bus = ToolBagTestItems.ordinary(1),
            card = ToolBagTestItems.ordinary(1);
        NBTTagCompound old = multipart(5, cable, inventory(card, 2, 0));
        NBTTagCompound target = multipart(5, bus, inventory(card, 3, 0));
        BlueprintBill needed = new BlueprintBill(), returned = new BlueprintBill();
        BlueprintReconciliation.compare(target, old, needed, returned);
        assertEquals(2, needed.entries.size());
        assertTrue(BlueprintState.matches(bus, needed.entries.get(0).item));
        assertEquals(1, needed.entries.get(1).required);
        assertEquals(1, returned.entries.size());
        assertTrue(BlueprintState.matches(cable, returned.entries.get(0).item));
        NBTTagCompound rotated = BlueprintParts.rotate(target, 1);
        assertTrue(
            BlueprintParts.parts(rotated)
                .containsKey(3));
        assertFalse(
            BlueprintParts.parts(rotated)
                .containsKey(5));
        assertEquals(
            5,
            BlueprintParts.parts(target)
                .keySet()
                .iterator()
                .next()
                .intValue());
    }

    private static NBTTagCompound multipart(int side, ItemStack material, NBTTagCompound contents) {
        NBTTagCompound settings = new NBTTagCompound(), part = new NBTTagCompound();
        settings.setString("adapter", "multipart");
        part.setInteger("side", side);
        part.setTag("material", BlueprintState.writeItem(material));
        part.setTag("settings", contents);
        NBTTagList parts = new NBTTagList();
        parts.appendTag(part);
        settings.setTag("parts", parts);
        return settings;
    }
}
