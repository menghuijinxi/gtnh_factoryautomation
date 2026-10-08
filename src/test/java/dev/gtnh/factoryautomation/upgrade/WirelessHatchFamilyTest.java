package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.Test;

public class WirelessHatchFamilyTest {

    private static String family(boolean nhu, int tier, int amperes) {
        return WirelessHatchFamily
            .identify(
                nhu ? WirelessHatchFamily.NHU_MULTI : WirelessHatchFamily.GT_MULTI,
                nhu ? WirelessHatchFamily.GT_MULTI : WirelessHatchFamily.GT_ENERGY_MULTI,
                tier,
                amperes)
            .get();
    }

    private static UpgradeEntry entry(String id, boolean nhu, int tier, int amperes) {
        return new UpgradeEntry(id, family(nhu, tier, amperes), tier, "tier " + tier);
    }

    @Test
    public void nhuAndGtReceiversWithSameRatedAmperageShareVoltageProgression() {
        assertEquals(family(true, 8, 256), family(true, 9, 256));
        assertEquals(family(true, 12, 256), family(false, 13, 256));
        assertNotEquals(family(true, 8, 256), family(true, 9, 1024));
        assertNotEquals(family(false, 8, 16), family(false, 9, 64));
    }

    @Test
    public void allHighAmperageRegistrationsFollowTheirActualVoltageRanges() {
        // NHU 1.7.0 WirelessHatchMore: triangular IV..UMV registrations plus MAX.
        // GT 5.09.54.183 supplies UXV up to 16777216A; 67108864A exists only at MAX.
        int[] amperages = { 256, 1024, 4096, 16384, 65536, 262144, 1048576, 4194304, 16777216, 67108864 };
        List<UpgradeEntry> registrations = new ArrayList<>();
        for (int i = 0; i < amperages.length; i++) {
            int amperes = amperages[i];
            for (int tier = 5 + i; tier <= 12; tier++) {
                registrations.add(entry("nhu:" + tier + ":" + amperes, true, tier, amperes));
            }
            if (i < 9) registrations.add(entry("gt:13:" + amperes, false, 13, amperes));
            registrations.add(entry("nhu:14:" + amperes, true, 14, amperes));
        }
        UpgradeIndex index = new UpgradeIndex(registrations);
        for (UpgradeEntry source : registrations) {
            for (UpgradeDirection direction : UpgradeDirection.values()) {
                DetectionResult result = index.detect(source.getKey(), direction);
                int expectedTier = source.getTier() + (direction == UpgradeDirection.UPGRADE ? 1 : -1);
                if (expectedTier > 14 || expectedTier < minimumTier(amperages, source.getFamily())) {
                    assertTrue(
                        result.getCandidates()
                            .isEmpty());
                    assertEquals(
                        direction == UpgradeDirection.UPGRADE ? DetectionResult.Status.NO_HIGHER_REGISTERED
                            : DetectionResult.Status.NO_LOWER_REGISTERED,
                        result.getStatus());
                } else {
                    assertEquals(DetectionResult.Status.UNIQUE, result.getStatus());
                    assertFalse(result.skipsTier());
                    UpgradeEntry target = result.getCandidates()
                        .get(0);
                    assertEquals(expectedTier, target.getTier());
                    assertEquals(source.getFamily(), target.getFamily());
                }
            }
        }
    }

    private static int minimumTier(int[] amperages, String family) {
        for (int i = 0; i < amperages.length; i++) {
            if (family(true, 14, amperages[i]).equals(family)) return 5 + i;
        }
        throw new AssertionError("Unknown amperage family");
    }

    @Test
    public void crossModUpperBoundaryWorksInBothDirectionsWithoutIdOrNameContinuity() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(
                entry("mte:999", true, 14, 256),
                entry("mte:25281", true, 12, 256),
                entry("mte:42", false, 13, 256),
                entry("mte:1", false, 13, 1024)));
        assertEquals(
            "mte:42",
            index.detect("mte:25281")
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            "mte:999",
            index.detect("mte:42")
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            "mte:42",
            index.detect("mte:999", UpgradeDirection.DOWNGRADE)
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            "mte:25281",
            index.detect("mte:42", UpgradeDirection.DOWNGRADE)
                .getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void nhuLowVoltageReceiversConnectToGtEvOfTheSameAmperage() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(entry("nhu:hv", true, 3, 16), entry("gt:ev", false, 4, 16)));
        assertEquals(
            "gt:ev",
            index.detect("nhu:hv")
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            "nhu:hv",
            index.detect("gt:ev", UpgradeDirection.DOWNGRADE)
                .getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void unknownWirelessSubclassesAndDynamoHatchesDoNotInheritCompatibility() {
        for (String name : new String[] { "UnknownWirelessMulti",
            "com.Nxer.TwistSpaceTechnology.common.machine.singleBlock.hatch.GT_Hatch_InfiniteWirelessMulti",
            "com.xir.NHUtilities.common.machine.hatch.MTEWirelessHatchDynamoMulti" }) {
            assertFalse(WirelessHatchFamily.supportsMulti(name, WirelessHatchFamily.GT_MULTI));
            assertFalse(
                WirelessHatchFamily.identify(name, WirelessHatchFamily.GT_MULTI, 9, 256)
                    .isPresent());
        }
        assertFalse(WirelessHatchFamily.supportsMulti(WirelessHatchFamily.NHU_MULTI, "DifferentSuperclass"));
        assertFalse(WirelessHatchFamily.supportsMulti(null, null));
    }

    @Test
    public void duplicateTargetModelsRemainAmbiguousInsteadOfChoosingOne() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(
                entry("source", true, 8, 256),
                entry("target:a", true, 9, 256),
                entry("target:b", false, 9, 256)));
        assertEquals(
            DetectionResult.Status.AMBIGUOUS,
            index.detect("source")
                .getStatus());
        assertEquals(
            2,
            index.detect("source")
                .getCandidates()
                .size());
    }

    @Test
    public void missingRegistrationsStillReportVoltageGaps() {
        UpgradeIndex index = new UpgradeIndex(Arrays.asList(entry("umv", true, 12, 256), entry("max", true, 14, 256)));
        assertTrue(
            index.detect("umv")
                .skipsTier());
        assertTrue(
            index.detect("max", UpgradeDirection.DOWNGRADE)
                .skipsTier());
    }

    @Test
    public void invalidRegisteredFieldsAreRejectedWhileLargeAmperagesAreSupported() {
        assertFalse(
            WirelessHatchFamily.identify(WirelessHatchFamily.NHU_MULTI, WirelessHatchFamily.GT_MULTI, -1, 256)
                .isPresent());
        for (int amperes : new int[] { 0, -1 }) {
            Optional<String> result = WirelessHatchFamily
                .identify(WirelessHatchFamily.NHU_MULTI, WirelessHatchFamily.GT_MULTI, 8, amperes);
            assertFalse(result.isPresent());
        }
        assertTrue(
            WirelessHatchFamily.identify(WirelessHatchFamily.NHU_MULTI, WirelessHatchFamily.GT_MULTI, 14, 67108864)
                .isPresent());
    }
}
