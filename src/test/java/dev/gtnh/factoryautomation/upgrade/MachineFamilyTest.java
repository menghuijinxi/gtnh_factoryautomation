package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;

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
