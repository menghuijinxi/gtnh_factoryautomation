package dev.gtnh.factoryautomation.ae;

import static org.junit.Assert.*;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class CategoryCandidatesTest {

    @Test
    public void multiSelectionIncludesBothMaterialsAndArmorButExcludesOtherCategories() {
        CategoryCandidates<String, String> index = new CategoryCandidates<>();
        index.put("gold", "gold sword enchanted", ItemCategory.SWORD.bit());
        index.put("iron", "iron sword damaged", ItemCategory.SWORD.bit());
        index.put("helmet", "diamond helmet", ItemCategory.HELMET.bit());
        for (int i = 0; i < 10000; i++) index.put("dust" + i, "unrelated", ItemCategory.DUST.bit());
        int mask = ItemCategory.SWORD.bit() | ItemCategory.HELMET.bit();
        CategoryCandidates.Cursor cursor = new CategoryCandidates.Cursor();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 8; i++) seen.add(index.next(mask, cursor));
        assertEquals(3, seen.size());
        assertFalse(seen.contains("unrelated"));
        assertEquals(3, index.selectedSize(mask));
        assertNull(index.next(0, cursor));
    }

    @Test
    public void removalAndCategoryChangesKeepBucketPositionsValid() {
        CategoryCandidates<Integer, Integer> index = new CategoryCandidates<>();
        for (int i = 0; i < 500; i++) index.put(i, i, ItemCategory.EQUIPMENT);
        for (int i = 0; i < 500; i += 2) index.remove(i);
        for (int i = 1; i < 500; i += 4) index.put(i, i, ItemCategory.DUST.bit());
        assertEquals(250, index.size());
        assertEquals(125, index.selectedSize(ItemCategory.SWORD.bit()));
        CategoryCandidates.Cursor cursor = new CategoryCandidates.Cursor();
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 125; i++) seen.add(index.next(ItemCategory.SWORD.bit(), cursor));
        assertEquals(125, seen.size());
        for (int value : seen) assertEquals(3, value % 4);
    }

    @Test
    public void variantsAreUpdatedRemovedAndReinsertedWithoutRestartingCursor() {
        CategoryCandidates<String, String> index = new CategoryCandidates<>();
        CategoryCandidates.Cursor cursor = new CategoryCandidates.Cursor();
        index.put("a", "a", ItemCategory.SWORD.bit());
        index.put("b", "b", ItemCategory.SWORD.bit());
        assertEquals("a", index.next(ItemCategory.SWORD.bit(), cursor));
        index.put("a", "changed", ItemCategory.SWORD.bit());
        index.remove("b");
        assertEquals("changed", index.next(ItemCategory.SWORD.bit(), cursor));
        index.remove("a");
        assertNull(index.next(ItemCategory.SWORD.bit(), cursor));
        index.put("c", "new variant", ItemCategory.SWORD.bit());
        assertEquals("new variant", index.next(ItemCategory.SWORD.bit(), cursor));
        index.clear();
        assertEquals(0, index.size());
        assertNull(index.next(ItemCategory.ALL, cursor));
    }

    @Test
    public void roundRobinWillReachItemsBeyondPerTickWorkLimit() {
        CategoryCandidates<Integer, Integer> index = new CategoryCandidates<>();
        for (int i = 0; i < 1000; i++) index.put(i, i, ItemCategory.SWORD.bit());
        CategoryCandidates.Cursor cursor = new CategoryCandidates.Cursor();
        Set<Integer> visited = new HashSet<>();
        for (int tick = 0; tick < 8; tick++) {
            for (int attempt = 0; attempt < 128; attempt++) visited.add(index.next(ItemCategory.SWORD.bit(), cursor));
        }
        assertEquals(1000, visited.size());
    }

    @Test
    public void highBitProcessingBucketsExcludeOtherStagesAndTrackStockChanges() {
        CategoryCandidates<String, String> index = new CategoryCandidates<>();
        index.put("iron", "iron", ItemCategory.CRUSHED_PURIFIED.bit());
        index.put("diamond", "diamond", ItemCategory.GEM_CRUSHED_PURIFIED.bit());
        index.put("ruby", "ruby", ItemCategory.GEM_CRUSHED_PURIFIED.bit());
        for (int i = 0; i < 10000; i++) index.put("dirty" + i, "unrelated", ItemCategory.DUST_IMPURE.bit());
        int gems = ItemCategory.GEM_CRUSHED_PURIFIED.bit();
        CategoryCandidates.Cursor cursor = new CategoryCandidates.Cursor();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 4; i++) seen.add(index.next(gems, cursor));
        assertEquals(new HashSet<>(java.util.Arrays.asList("diamond", "ruby")), seen);
        assertEquals(2, index.selectedSize(gems));
        index.remove("diamond");
        assertEquals("ruby", index.next(gems, cursor));
        index.put("ruby", "ruby", ItemCategory.CRUSHED_CENTRIFUGED.bit());
        assertNull(index.next(gems, cursor));
    }
}
