package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.Test;

public class MachineFamilyTest {

    @Test
    public void verifiedInternalTierNamesFormOneSeries() {
        assertEquals(
            MachineFamily.identify("BasicMachine", "basicmachine.assembler.tier.01", 1, "assembler"),
            MachineFamily.identify("BasicMachine", "basicmachine.assembler.tier.02", 2, "assembler"));
    }

    @Test
    public void standardAndAdvancedMufflersUseNativeTiersAndRemainSeparateSeries() {
        List<UpgradeEntry> entries = new ArrayList<>();
        String standardType = "gregtech.api.metatileentity.implementations.MTEHatchMuffler";
        String advancedType = "gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchMufflerAdvanced";
        for (int tier = 1; tier <= 9; tier++) {
            String suffix = "tier.0" + tier;
            String standard = MachineFamily.identify(standardType, "hatch.muffler." + suffix, tier, "")
                .get();
            String advanced = MachineFamily.identify(advancedType, "hatch.muffler.adv." + suffix, tier, "")
                .get();
            assertNotEquals(standard, advanced);
            entries.add(new UpgradeEntry("standard-" + tier, standard, tier, "V" + tier));
            entries.add(new UpgradeEntry("advanced-" + tier, advanced, tier, "V" + tier));
        }
        UpgradeIndex index = new UpgradeIndex(entries);
        assertEquals(2, index.familyCount());
        for (String prefix : new String[] { "standard-", "advanced-" }) {
            for (int tier = 1; tier < 9; tier++) {
                assertEquals(
                    prefix + (tier + 1),
                    index.detect(prefix + tier)
                        .getCandidates()
                        .get(0)
                        .getKey());
                assertEquals(
                    prefix + tier,
                    index.detect(prefix + (tier + 1), UpgradeDirection.DOWNGRADE)
                        .getCandidates()
                        .get(0)
                        .getKey());
            }
            assertEquals(
                DetectionResult.Status.NO_LOWER_REGISTERED,
                index.detect(prefix + 1, UpgradeDirection.DOWNGRADE)
                    .getStatus());
            assertEquals(
                DetectionResult.Status.NO_HIGHER_REGISTERED,
                index.detect(prefix + 9)
                    .getStatus());
            assertTrue(
                index.detect(prefix + 1)
                    .hasUsableTargets());
        }
    }

    @Test
    public void sharedImplementationDoesNotMergeDifferentMachines() {
        assertNotEquals(
            MachineFamily.identify("BasicMachine", "basicmachine.assembler.tier.01", 1, "common"),
            MachineFamily.identify("BasicMachine", "basicmachine.unboxinator.tier.02", 2, "common"));
    }

    @Test
    public void variantsClassesAndRecipesRemainSeparate() {
        Optional<String> base = MachineFamily.identify("Buffer", "batterybuffer.tier.01.slots.4", 1, "");
        assertNotEquals(base, MachineFamily.identify("Buffer", "batterybuffer.tier.02.slots.16", 2, ""));
        assertNotEquals(base, MachineFamily.identify("OtherBuffer", "batterybuffer.tier.02.slots.4", 2, ""));
        assertNotEquals(base, MachineFamily.identify("Buffer", "batterybuffer.tier.02.slots.4", 2, "other"));
    }

    @Test
    public void inconsistentOrMissingTierIsNotGuessed() {
        assertFalse(
            MachineFamily.identify("Machine", "machine.tier.02", 3, "")
                .isPresent());
        assertFalse(
            MachineFamily.identify("Machine", "machine.mv", 2, "")
                .isPresent());
        assertFalse(
            MachineFamily.identify("Machine", "machine.1234", 2, "")
                .isPresent());
        assertFalse(
            MachineFamily.identify("Machine", "machine.tier.01.tier.02", 1, "")
                .isPresent());
        assertFalse(
            MachineFamily.identify("Machine", null, 1, "")
                .isPresent());
    }

    @Test
    public void wirelessReceiverAndEachRatedAmperageHaveSeparateVoltageSeries() {
        Optional<String> single = MachineFamily.identify("MTEWirelessEnergy", "hatch.wireless.receiver.tier.08", 8, "");
        assertEquals(single, MachineFamily.identify("MTEWirelessEnergy", "hatch.wireless.receiver.tier.09", 9, ""));
        Optional<String> multi = MachineFamily
            .identify("MTEHatchWirelessMulti", "hatch.energywirelessmulti16.tier.08", 8, "");
        assertEquals(
            multi,
            MachineFamily.identify("MTEHatchWirelessMulti", "hatch.energywirelessmulti16.tier.09", 9, ""));
        assertNotEquals(single, multi);
        assertNotEquals(
            multi,
            MachineFamily.identify("MTEHatchWirelessMulti", "hatch.energywirelessmulti64.tier.09", 9, ""));
        assertNotEquals(
            multi,
            MachineFamily.identify("MTEHatchWirelessMulti", "hatch.energywirelesstunnel1.tier.09", 9, ""));
    }
}
