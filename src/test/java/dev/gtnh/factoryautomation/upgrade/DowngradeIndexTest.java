package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

public class DowngradeIndexTest {

    private static UpgradeEntry entry(String key, String family, int tier) {
        return new UpgradeEntry(key, family, tier, "grade " + tier);
    }

    @Test
    public void descendingTierIgnoresIdAndRegistrationOrder() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays
                .asList(entry("mte:42", "machine", 3), entry("mte:900", "machine", 1), entry("mte:750", "machine", 2)));
        DetectionResult result = index.detect("mte:42", UpgradeDirection.DOWNGRADE);
        assertEquals(DetectionResult.Status.UNIQUE, result.getStatus());
        assertEquals(
            "mte:750",
            result.getCandidates()
                .get(0)
                .getKey());
        assertFalse(result.skipsTier());
    }

    @Test
    public void reverseCoilUsesTierRatherThanMetadataMinusOne() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(entry("coil@5", "coil", 6), entry("coil@9", "coil", 5), entry("coil@4", "coil", 4)));
        assertEquals(
            "coil@9",
            index.detect("coil@5", UpgradeDirection.DOWNGRADE)
                .getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void reverseCasingCanCrossBlocks() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(entry("block:NH@10", "casing", 11), entry("block:1@9", "casing", 10)));
        assertEquals(
            "block:1@9",
            index.detect("block:NH@10", UpgradeDirection.DOWNGRADE)
                .getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void lowestTierHasNoLowerTargetEvenWhenAnotherFamilyHasOne() {
        UpgradeIndex index = new UpgradeIndex(Arrays.asList(entry("base", "family", 3), entry("other", "other", 2)));
        DetectionResult result = index.detect("base", UpgradeDirection.DOWNGRADE);
        assertEquals(DetectionResult.Status.NO_LOWER_REGISTERED, result.getStatus());
        assertTrue(
            result.getCandidates()
                .isEmpty());
    }

    @Test
    public void ambiguousLowerTierIsNotResolvedByIdOrSameTier() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(
                entry("top", "family", 3),
                entry("same", "family", 3),
                entry("a", "family", 2),
                entry("b", "family", 2),
                entry("low", "family", 1)));
        DetectionResult result = index.detect("top", UpgradeDirection.DOWNGRADE);
        assertEquals(DetectionResult.Status.AMBIGUOUS, result.getStatus());
        assertEquals(
            2,
            result.getCandidates()
                .size());
        assertEquals(
            "a",
            result.getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            "b",
            result.getCandidates()
                .get(1)
                .getKey());
    }

    @Test
    public void downgradeGapIsReportedAndDoesNotWrap() {
        UpgradeIndex index = new UpgradeIndex(Arrays.asList(entry("top", "family", 5), entry("base", "family", 2)));
        assertTrue(
            index.detect("top", UpgradeDirection.DOWNGRADE)
                .skipsTier());
        assertEquals(
            DetectionResult.Status.NO_HIGHER_REGISTERED,
            index.detect("top")
                .getStatus());
        assertEquals(
            DetectionResult.Status.NO_LOWER_REGISTERED,
            index.detect("base", UpgradeDirection.DOWNGRADE)
                .getStatus());
    }

    @Test
    public void switchingDirectionUsesSameFamilyInBothDirections() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(
                entry("base", "family", 1),
                entry("middle", "family", 2),
                entry("top", "family", 3),
                entry("other", "other", 1)));
        assertEquals(
            "base",
            index.detect("middle", UpgradeDirection.DOWNGRADE)
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            "top",
            index.detect("middle", UpgradeDirection.UPGRADE)
                .getCandidates()
                .get(0)
                .getKey());
    }
}
