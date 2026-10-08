package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.Test;

public class TieredBlockFamilyTest {

    private static final String SEED_BED = "cropsnh:cropsnh.seedBed";

    private static UpgradeIndex farm(String name, int minTier, int maxTier) {
        return new UpgradeIndex(
            TieredBlockFamily.entries(
                name,
                IntStream.rangeClosed(minTier, maxTier)
                    .boxed()
                    .collect(Collectors.toList()),
                meta -> meta >= minTier && meta <= maxTier ? meta : null,
                Integer::toString)
                .values());
    }

    @Test
    public void seedBedSupportsEveryMvToUxvStepInBothDirections() {
        UpgradeIndex index = farm(SEED_BED, 2, 13);
        assertEquals(12, index.size());
        for (int tier = 2; tier < 13; tier++) {
            DetectionResult next = index.detect(TieredBlockFamily.key(SEED_BED, tier));
            assertEquals(DetectionResult.Status.UNIQUE, next.getStatus());
            assertEquals(
                TieredBlockFamily.key(SEED_BED, tier + 1),
                next.getCandidates()
                    .get(0)
                    .getKey());
            assertFalse(next.skipsTier());
            DetectionResult previous = index
                .detect(TieredBlockFamily.key(SEED_BED, tier + 1), UpgradeDirection.DOWNGRADE);
            assertEquals(
                TieredBlockFamily.key(SEED_BED, tier),
                previous.getCandidates()
                    .get(0)
                    .getKey());
        }
        assertEquals(
            DetectionResult.Status.NO_LOWER_REGISTERED,
            index.detect(TieredBlockFamily.key(SEED_BED, 2), UpgradeDirection.DOWNGRADE)
                .getStatus());
        assertEquals(
            DetectionResult.Status.NO_HIGHER_REGISTERED,
            index.detect(TieredBlockFamily.key(SEED_BED, 13))
                .getStatus());
    }

    @Test
    public void componentTypesCannotBeSubstitutedForEachOther() {
        List<UpgradeEntry> registrations = new ArrayList<>();
        for (String name : Arrays.asList(
            SEED_BED,
            "cropsnh:cropsnh.growthAccelerationUnit",
            "cropsnh:cropsnh.overclockedGrowthAccelerationUnit")) {
            registrations.addAll(
                TieredBlockFamily.entries(name, Arrays.asList(7, 8, 9), meta -> meta, Integer::toString)
                    .values());
        }
        UpgradeIndex index = new UpgradeIndex(registrations);
        assertEquals(3, index.familyCount());
        DetectionResult next = index.detect(TieredBlockFamily.key(SEED_BED, 7));
        assertEquals(DetectionResult.Status.UNIQUE, next.getStatus());
        assertEquals(
            TieredBlockFamily.key(SEED_BED, 8),
            next.getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void overclockedComponentHasItsOwnZpmLowerBoundary() {
        String name = "cropsnh:cropsnh.overclockedGrowthAccelerationUnit";
        UpgradeIndex index = farm(name, 7, 13);
        assertEquals(7, index.size());
        assertEquals(
            DetectionResult.Status.NO_LOWER_REGISTERED,
            index.detect(TieredBlockFamily.key(name, 7), UpgradeDirection.DOWNGRADE)
                .getStatus());
        assertEquals(
            DetectionResult.Status.UNSUPPORTED,
            index.detect(TieredBlockFamily.key(name, 6))
                .getStatus());
    }

    @Test
    public void nextVariantUsesTierApiRatherThanConsecutiveMetadata() {
        Map<Integer, Integer> grades = new java.util.HashMap<>();
        grades.put(9, 2);
        grades.put(4, 3);
        grades.put(12, 4);
        UpgradeIndex index = new UpgradeIndex(
            TieredBlockFamily.entries(SEED_BED, Arrays.asList(4, 12, 9), grades::get, Integer::toString)
                .values());
        assertEquals(
            TieredBlockFamily.key(SEED_BED, 4),
            index.detect(TieredBlockFamily.key(SEED_BED, 9))
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            TieredBlockFamily.key(SEED_BED, 9),
            index.detect(TieredBlockFamily.key(SEED_BED, 4), UpgradeDirection.DOWNGRADE)
                .getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void unregisteredAndRejectedVariantsDoNotCreateTargets() {
        UpgradeIndex index = new UpgradeIndex(
            TieredBlockFamily
                .entries(SEED_BED, Arrays.asList(null, 1, 2, 2, 4), meta -> meta >= 2 ? meta : null, Integer::toString)
                .values());
        assertEquals(2, index.size());
        assertEquals(
            DetectionResult.Status.UNSUPPORTED,
            index.detect(TieredBlockFamily.key(SEED_BED, 1))
                .getStatus());
        assertEquals(
            DetectionResult.Status.UNSUPPORTED,
            index.detect(TieredBlockFamily.key(SEED_BED, 3))
                .getStatus());
        assertTrue(
            index.detect(TieredBlockFamily.key(SEED_BED, 2))
                .skipsTier());
    }
}
