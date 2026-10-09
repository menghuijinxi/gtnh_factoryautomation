package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.BeforeClass;
import org.junit.Test;

import com.gtnewhorizon.structurelib.structure.IItemSource;

public class EnergyVoltageIndexTest {

    private final List<EnergyConnectionIndex.Rating> ratings = new ArrayList<>();
    private final Map<String, ItemStack> items = new LinkedHashMap<>();
    private final Item item = new Item();

    @BeforeClass
    public static void registerRawDamageHelper() throws ReflectiveOperationException {
        UpgradeTargetSelectionTest.registerRawDamageHelper();
    }

    private void add(String key, EnergyHatchFamily.Kind kind, int voltage, int amperes) {
        ratings.add(new EnergyConnectionIndex.Rating(key, kind, voltage, amperes, "V" + voltage));
        items.put(key, new ItemStack(item, 1, items.size() * 7));
    }

    private List<ItemStack> options(DetectionResult result) {
        return result.getCandidates()
            .stream()
            .map(
                entry -> items.get(entry.getKey())
                    .copy())
            .collect(Collectors.toList());
    }

    private IItemSource stock(Map<String, Integer> counts) {
        return (filter, simulate, requested) -> {
            assertTrue("Preview must never remove stock", simulate);
            Map<ItemStack, Integer> available = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> entry : counts.entrySet()) {
                ItemStack stack = items.get(entry.getKey())
                    .copy();
                if (filter.test(stack)) available.put(stack, Math.min(requested, entry.getValue()));
            }
            return available;
        };
    }

    private UpgradeTargetSelection select(String source, UpgradeDirection direction, int count,
        Map<String, Integer> stock) {
        return UpgradeTargetSelection.preview(
            new EnergyVoltageIndex(ratings).targets(source, direction),
            this::options,
            count,
            false,
            () -> stock(stock));
    }

    private static String target(UpgradeTargetSelection selection) {
        return selection.detection.getCandidates()
            .get(0)
            .getKey();
    }

    private static List<String> keys(List<DetectionResult> targets) {
        return targets.stream()
            .map(
                result -> result.getCandidates()
                    .get(0)
                    .getKey())
            .collect(Collectors.toList());
    }

    @Test
    public void sameAmperageFiveVoltagesAwayBeatsDifferentAmperageOneVoltageAwayInBothDirections() {
        for (UpgradeDirection direction : UpgradeDirection.values()) {
            ratings.clear();
            items.clear();
            int sourceVoltage = direction == UpgradeDirection.UPGRADE ? 6 : 11;
            int nearVoltage = direction == UpgradeDirection.UPGRADE ? 7 : 10;
            int farVoltage = direction == UpgradeDirection.UPGRADE ? 11 : 6;
            add("source", EnergyHatchFamily.Kind.WIRELESS, sourceVoltage, 16);
            add("near-different", EnergyHatchFamily.Kind.WIRELESS, nearVoltage, 64);
            add("far-same", EnergyHatchFamily.Kind.WIRELESS, farVoltage, 16);
            Map<String, Integer> stock = new LinkedHashMap<>();
            stock.put("near-different", 3);
            stock.put("far-same", 3);
            assertEquals("far-same", target(select("source", direction, 3, stock)));
        }
    }

    @Test
    public void allSameAmperageGradesAreTriedBeforeFallbackEvenWhenNearestSameGradeIsShort() {
        add("source", EnergyHatchFamily.Kind.LASER, 6, 256);
        add("same-near", EnergyHatchFamily.Kind.LASER, 7, 256);
        add("same-far", EnergyHatchFamily.Kind.LASER, 11, 256);
        add("different-near", EnergyHatchFamily.Kind.LASER, 7, 1024);
        Map<String, Integer> stock = new LinkedHashMap<>();
        stock.put("same-near", 2);
        stock.put("same-far", 3);
        stock.put("different-near", 20);
        UpgradeTargetSelection selected = select("source", UpgradeDirection.UPGRADE, 3, stock);
        assertEquals("same-far", target(selected));
        assertEquals(3, selected.materials.available);
    }

    @Test
    public void fallbackCanUseEitherHigherOrLowerAmperageWhenAllSameAmperageStockIsMissing() {
        add("source", EnergyHatchFamily.Kind.WIRED, 6, 16);
        add("same", EnergyHatchFamily.Kind.WIRED, 9, 16);
        add("lower", EnergyHatchFamily.Kind.WIRED, 7, 4);
        add("higher", EnergyHatchFamily.Kind.WIRED, 7, 64);
        for (String key : Arrays.asList("lower", "higher")) {
            UpgradeTargetSelection selected = select(
                "source",
                UpgradeDirection.UPGRADE,
                3,
                Collections.singletonMap(key, 3));
            assertEquals(key, target(selected));
            for (int i = 0; i < 3; i++) assertEquals(
                items.get(key)
                    .getItemDamage(),
                selected.materials.replacement(i)
                    .getItemDamage());
        }
    }

    @Test
    public void fallbackRemainsReachableWhenNoSameAmperageVoltageWasRegistered() {
        add("source", EnergyHatchFamily.Kind.LASER, 7, 1024);
        add("fallback-up", EnergyHatchFamily.Kind.LASER, 9, 4096);
        add("fallback-down", EnergyHatchFamily.Kind.LASER, 6, 256);
        EnergyVoltageIndex index = new EnergyVoltageIndex(ratings);
        for (UpgradeDirection direction : UpgradeDirection.values()) {
            String expected = direction == UpgradeDirection.UPGRADE ? "fallback-up" : "fallback-down";
            assertEquals(UpgradeFailure.READY, UpgradeService.detectionFailure(index.detect("source", direction)));
            assertEquals(expected, target(select("source", direction, 2, Collections.singletonMap(expected, 2))));
        }
    }

    @Test
    public void fallbackUsesNearestVoltageThenNearestAmperageAndDoesNotDependOnIds() {
        add("source", EnergyHatchFamily.Kind.WIRELESS, 6, 16);
        add("far-same", EnergyHatchFamily.Kind.WIRELESS, 11, 16);
        add("a-far-voltage", EnergyHatchFamily.Kind.WIRELESS, 9, 4);
        add("z-near-higher-amperage", EnergyHatchFamily.Kind.WIRELESS, 7, 64);
        add("m-near-lower-amperage", EnergyHatchFamily.Kind.WIRELESS, 7, 4);
        assertEquals(
            Arrays.asList("far-same", "m-near-lower-amperage", "z-near-higher-amperage", "a-far-voltage"),
            keys(new EnergyVoltageIndex(ratings).targets("source", UpgradeDirection.UPGRADE)));
    }

    @Test
    public void wrongConnectionWrongDirectionAndEqualVoltageAreNeverVoltageFallbacks() {
        add("source", EnergyHatchFamily.Kind.LASER, 7, 256);
        add("wireless", EnergyHatchFamily.Kind.WIRELESS, 8, 256);
        add("wired", EnergyHatchFamily.Kind.WIRED, 8, 16);
        add("peer", EnergyHatchFamily.Kind.LASER, 7, 1024);
        add("up", EnergyHatchFamily.Kind.LASER, 8, 1024);
        add("down", EnergyHatchFamily.Kind.LASER, 6, 64);
        EnergyVoltageIndex index = new EnergyVoltageIndex(ratings);
        assertEquals(Collections.singletonList("up"), keys(index.targets("source", UpgradeDirection.UPGRADE)));
        assertEquals(Collections.singletonList("down"), keys(index.targets("source", UpgradeDirection.DOWNGRADE)));
    }

    @Test
    public void insufficientSameAmperageCanUseFullFallbackButRatingsCannotBeMixed() {
        add("source", EnergyHatchFamily.Kind.WIRED, 6, 16);
        add("same", EnergyHatchFamily.Kind.WIRED, 7, 16);
        add("fallback", EnergyHatchFamily.Kind.WIRED, 7, 64);
        Map<String, Integer> stock = new LinkedHashMap<>();
        stock.put("same", 2);
        stock.put("fallback", 3);
        UpgradeTargetSelection selected = select("source", UpgradeDirection.UPGRADE, 3, stock);
        assertEquals("fallback", target(selected));
        assertEquals(3, selected.materials.available);
        stock.put("fallback", 1);
        selected = select("source", UpgradeDirection.UPGRADE, 3, stock);
        assertEquals("same", target(selected));
        assertEquals(2, selected.materials.available);
    }

    @Test
    public void oneUvAndOneUhvCannotPayForTwoHatchesOfOneVoltage() {
        add("source", EnergyHatchFamily.Kind.WIRED, 7, 16);
        add("uv", EnergyHatchFamily.Kind.WIRED, 8, 16);
        add("uhv", EnergyHatchFamily.Kind.WIRED, 9, 16);
        // GT machine variants share an Item and are distinguished by their metadata.
        Map<String, Integer> stock = new LinkedHashMap<>();
        stock.put("uv", 1);
        stock.put("uhv", 1);
        UpgradeTargetSelection selected = select("source", UpgradeDirection.UPGRADE, 2, stock);
        assertEquals("uv", target(selected));
        assertEquals(1, selected.materials.available);
        assertEquals(
            0,
            selected.materials.take(
                stock(stock),
                stack -> { throw new AssertionError("Different voltages must not pay for an incomplete group"); }));
        stock.put("uhv", 2);
        selected = select("source", UpgradeDirection.UPGRADE, 2, stock);
        assertEquals("uhv", target(selected));
        assertEquals(2, selected.materials.available);
    }

    @Test
    public void creativeKeepsSameAmperagePriorityWithoutQueryingMaterials() {
        add("source", EnergyHatchFamily.Kind.WIRELESS, 6, 16);
        add("near-different", EnergyHatchFamily.Kind.WIRELESS, 7, 64);
        add("far-same", EnergyHatchFamily.Kind.WIRELESS, 11, 16);
        UpgradeTargetSelection selected = UpgradeTargetSelection.preview(
            new EnergyVoltageIndex(ratings).targets("source", UpgradeDirection.UPGRADE),
            this::options,
            3,
            true,
            () -> { throw new AssertionError("Creative must not access stock"); });
        assertEquals("far-same", target(selected));
    }

    @Test
    public void duplicateSameRatingRemainsAmbiguousAndDifferentAmperagesAreSeparateChoices() {
        add("source", EnergyHatchFamily.Kind.WIRELESS, 6, 16);
        add("same-a", EnergyHatchFamily.Kind.WIRELESS, 7, 16);
        add("same-b", EnergyHatchFamily.Kind.WIRELESS, 7, 16);
        add("fallback", EnergyHatchFamily.Kind.WIRELESS, 7, 64);
        EnergyVoltageIndex index = new EnergyVoltageIndex(ratings);
        assertEquals(
            DetectionResult.Status.AMBIGUOUS,
            index.detect("source", UpgradeDirection.UPGRADE)
                .getStatus());
        assertEquals(
            2,
            index.targets("source", UpgradeDirection.UPGRADE)
                .size());
        assertEquals(
            2,
            index.targets("source", UpgradeDirection.UPGRADE)
                .get(0)
                .getCandidates()
                .size());
        assertEquals(
            "fallback",
            target(select("source", UpgradeDirection.UPGRADE, 3, Collections.singletonMap("fallback", 3))));
    }

    @Test
    public void snapshotsAndBoundariesRetainOriginalDetectionFailures() {
        add("low", EnergyHatchFamily.Kind.WIRED, 1, 2);
        add("high", EnergyHatchFamily.Kind.WIRED, 14, 64);
        EnergyVoltageIndex index = new EnergyVoltageIndex(ratings);
        assertEquals(
            DetectionResult.Status.NO_HIGHER_REGISTERED,
            index.detect("high", UpgradeDirection.UPGRADE)
                .getStatus());
        assertEquals(
            DetectionResult.Status.NO_LOWER_REGISTERED,
            index.detect("low", UpgradeDirection.DOWNGRADE)
                .getStatus());
        assertTrue(index.contains("low"));
        assertFalse(index.contains("unknown"));
        assertTrue(
            index.targets("unknown", UpgradeDirection.UPGRADE)
                .isEmpty());
        assertThrows(
            UnsupportedOperationException.class,
            () -> index.targets("low", UpgradeDirection.UPGRADE)
                .clear());
        Collections.reverse(ratings);
        assertEquals(
            keys(index.targets("low", UpgradeDirection.UPGRADE)),
            keys(new EnergyVoltageIndex(ratings).targets("low", UpgradeDirection.UPGRADE)));
        ratings.clear();
        assertEquals(Collections.singletonList("high"), keys(index.targets("low", UpgradeDirection.UPGRADE)));
    }
}
