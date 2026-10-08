package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.UUID;

import org.junit.Test;

public class WirelessHatchStateTest {

    @Test
    public void savedWirelessAccountMustMatchLiveOwner() throws Exception {
        UUID owner = UUID.fromString("63571a0d-8d45-4d74-9dc9-12441c70b895");
        WirelessHatchState.validateOwner(owner.toString(), owner);
        assertEquals(
            UpgradeFailure.SPECIAL_STATE,
            assertThrows(UpgradeException.class, () -> WirelessHatchState.validateOwner("", owner)).failure);
        assertEquals(
            UpgradeFailure.SPECIAL_STATE,
            assertThrows(
                UpgradeException.class,
                () -> WirelessHatchState.validateOwner(owner.toString(), null)).failure);
        assertEquals(
            UpgradeFailure.SPECIAL_STATE,
            assertThrows(
                UpgradeException.class,
                () -> WirelessHatchState.validateOwner(
                    UUID.randomUUID()
                        .toString(),
                    owner)).failure);
    }

    @Test
    public void configurableAmperageMustFitTheSameRatedModel() throws Exception {
        WirelessHatchState.validateAmperage(3, 16, 16);
        WirelessHatchState.validateAmperage(16, 16, 16);
        for (int[] values : new int[][] { { 0, 16, 16 }, { -1, 16, 16 }, { 17, 16, 16 }, { 3, 16, 64 }, { 1, 0, 0 } }) {
            assertEquals(
                UpgradeFailure.SPECIAL_STATE,
                assertThrows(
                    UpgradeException.class,
                    () -> WirelessHatchState.validateAmperage(values[0], values[1], values[2])).failure);
        }
    }

    @Test
    public void downgradeCapacityUsesConfiguredAmperageInsteadOfPrototypeMaximum() throws Exception {
        long configured = WirelessHatchState.capacity(1000, 1, 2);
        long rated = WirelessHatchState.capacity(1000, 1, 16);
        assertEquals(1000, configured);
        assertEquals(8000, rated);
        assertEquals(1000, MachineStateMigration.retainedEnergy(1000, configured));
        assertEquals(1000, MachineStateMigration.retainedEnergy(1001, configured));
    }

    @Test
    public void highTierOverflowScalingMatchesWirelessCapacityAndRetainsLargeLongValues() throws Exception {
        long storage = 123456789012345L;
        assertEquals((long) (storage / (2 * 3.25) * 64), WirelessHatchState.capacity(storage, 3.25, 64));
        assertEquals(9876543210L, MachineStateMigration.retainedEnergy(9876543210L, 9876543211L));
    }

    @Test
    public void invalidOrOverflowedCapacityAndNegativeEnergyAreRejected() {
        for (double divisor : new double[] { 0, 0.5, Double.NaN, Double.POSITIVE_INFINITY }) {
            assertEquals(
                UpgradeFailure.SPECIAL_STATE,
                assertThrows(UpgradeException.class, () -> WirelessHatchState.capacity(1000, divisor, 4)).failure);
        }
        assertEquals(
            UpgradeFailure.SPECIAL_STATE,
            assertThrows(UpgradeException.class, () -> WirelessHatchState.capacity(-1, 1, 4)).failure);
        assertEquals(
            UpgradeFailure.SPECIAL_STATE,
            assertThrows(UpgradeException.class, () -> MachineStateMigration.retainedEnergy(-1, 1000)).failure);
        assertEquals(
            UpgradeFailure.SPECIAL_STATE,
            assertThrows(UpgradeException.class, () -> MachineStateMigration.retainedEnergy(0, 0)).failure);
    }
}
