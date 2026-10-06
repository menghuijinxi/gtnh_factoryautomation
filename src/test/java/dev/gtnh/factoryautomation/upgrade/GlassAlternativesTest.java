package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class GlassAlternativesTest {

    private final UpgradeIndex index = new UpgradeIndex(
        Arrays.asList(
            glass("hv", 3),
            glass("titanium", 4),
            glass("mana", 4),
            glass("tungstensteel", 5),
            glass("elf", 5),
            glass("rpp", 6),
            new UpgradeEntry("machine4", "machine", 4, "EV"),
            new UpgradeEntry("machine5a", "machine", 5, "IV"),
            new UpgradeEntry("machine5b", "machine", 5, "IV")),
        Collections.singleton("glass:grade"));

    private static UpgradeEntry glass(String id, int tier) {
        return new UpgradeEntry(id, "glass:grade", tier, Integer.toString(tier));
    }

    @Test
    public void primaryAndSpecialGlassShareAllNextGradeCandidates() {
        DetectionResult primary = index.detect("titanium");
        DetectionResult special = index.detect("mana");
        assertEquals(DetectionResult.Status.EQUIVALENT, primary.getStatus());
        assertEquals(primary.getStatus(), special.getStatus());
        assertEquals(primary.getCandidates(), special.getCandidates());
        assertEquals(
            2,
            special.getCandidates()
                .size());
        assertEquals(
            5,
            special.getCandidates()
                .get(0)
                .getTier());
        assertTrue(special.hasUsableTargets());
    }

    @Test
    public void elfGlassCanDowngradeToAllEvAlternatives() {
        DetectionResult result = index.detect("elf", UpgradeDirection.DOWNGRADE);
        assertEquals(DetectionResult.Status.EQUIVALENT, result.getStatus());
        assertEquals(
            2,
            result.getCandidates()
                .size());
        assertEquals(
            4,
            result.getCandidates()
                .get(0)
                .getTier());
        assertFalse(result.skipsTier());
    }

    @Test
    public void sameGradeAlternativesDoNotBecomeExtraUpgradeSteps() {
        assertEquals(
            6,
            index.detect("elf")
                .getCandidates()
                .get(0)
                .getTier());
        assertEquals(
            DetectionResult.Status.NO_LOWER_REGISTERED,
            index.detect("hv", UpgradeDirection.DOWNGRADE)
                .getStatus());
    }

    @Test
    public void machineAmbiguityRemainsBlocked() {
        DetectionResult result = index.detect("machine4");
        assertEquals(DetectionResult.Status.AMBIGUOUS, result.getStatus());
        assertFalse(result.hasUsableTargets());
    }

    @Test
    public void unregisteredGlassesAndTierGapsAreNotInferred() {
        assertEquals(
            DetectionResult.Status.UNSUPPORTED,
            index.detect("unregisteredGlass")
                .getStatus());
        UpgradeIndex gaps = new UpgradeIndex(
            Arrays.asList(glass("hv", 3), glass("elf", 5)),
            Collections.singleton("glass:grade"));
        assertTrue(
            gaps.detect("hv")
                .skipsTier());
    }
}
