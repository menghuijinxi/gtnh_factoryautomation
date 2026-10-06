package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class UpgradeIndexTest {

    private static UpgradeEntry entry(String id, String family, int tier) {
        return new UpgradeEntry(id, family, tier, "grade " + tier);
    }

    @Test
    public void nonMonotonicCoilMetadataUsesGradeInsteadOfMetadata() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(entry("coil@5", "coil", 6), entry("coil@4", "coil", 4), entry("coil@9", "coil", 5)));
        DetectionResult result = index.detect("coil@4");
        assertEquals(DetectionResult.Status.UNIQUE, result.getStatus());
        assertEquals(
            "coil@9",
            result.getCandidates()
                .get(0)
                .getKey());
        assertFalse(result.skipsTier());
    }

    @Test
    public void idsAndRegistrationOrderDoNotDetermineNextMachine() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(
                entry("mte:999", "assembler", 1),
                entry("mte:44", "assembler", 3),
                entry("mte:650", "assembler", 2),
                entry("mte:1000", "macerator", 2)));
        assertEquals(
            "mte:650",
            index.detect("mte:999")
                .getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void crossBlockCasingChainIsPreserved() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(entry("block:casings1@9", "casing", 10), entry("block:casingsNH@10", "casing", 11)));
        assertEquals(
            "block:casingsNH@10",
            index.detect("block:casings1@9")
                .getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void ambiguousTargetsRemainCandidatesAndDoNotIncludeSameTier() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(
                entry("base", "glass", 3),
                entry("same", "glass", 3),
                entry("a", "glass", 4),
                entry("b", "glass", 4),
                entry("later", "glass", 5)));
        DetectionResult result = index.detect("base");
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
    }

    @Test
    public void missingTierReportsActualTargetAndGap() {
        UpgradeIndex index = new UpgradeIndex(Arrays.asList(entry("lv", "series", 1), entry("hv", "series", 3)));
        DetectionResult result = index.detect("lv");
        assertEquals(
            "hv",
            result.getCandidates()
                .get(0)
                .getKey());
        assertTrue(result.skipsTier());
    }

    @Test
    public void highestRegisteredTierAndUnknownIdentityAreDifferent() {
        UpgradeIndex index = new UpgradeIndex(Collections.singletonList(entry("top", "series", 14)));
        assertEquals(
            DetectionResult.Status.NO_HIGHER_REGISTERED,
            index.detect("top")
                .getStatus());
        assertEquals(
            DetectionResult.Status.UNSUPPORTED,
            index.detect("unknown")
                .getStatus());
    }

    @Test
    public void duplicateRegistryEntriesDoNotCreateAmbiguity() {
        UpgradeEntry target = entry("top", "series", 2);
        UpgradeIndex index = new UpgradeIndex(Arrays.asList(entry("base", "series", 1), target, target));
        assertEquals(2, index.size());
        assertEquals(
            DetectionResult.Status.UNIQUE,
            index.detect("base")
                .getStatus());
    }

    @Test(expected = IllegalArgumentException.class)
    public void conflictingIdentityIsRejected() {
        new UpgradeIndex(Arrays.asList(entry("same", "series", 1), entry("same", "series", 2)));
    }

    @Test
    public void explicitlyVerifiedGlassGradeAllowsRegisteredSubstitutes() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(entry("vanilla", "glass", 3), entry("ev", "glass", 4)),
            Collections.singleton("glass"));
        DetectionResult result = index.detect("vanilla");
        assertEquals(DetectionResult.Status.EQUIVALENT, result.getStatus());
        assertTrue(result.hasUsableTargets());
        assertEquals(
            1,
            result.getCandidates()
                .size());
    }

    @Test(expected = UnsupportedOperationException.class)
    public void callerCannotChangeCachedCandidates() {
        UpgradeIndex index = new UpgradeIndex(Arrays.asList(entry("base", "series", 1), entry("top", "series", 2)));
        index.detect("base")
            .getCandidates()
            .clear();
    }
}
