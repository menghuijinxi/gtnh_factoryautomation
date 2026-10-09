package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class EnergyHatchUpgradesTest {

    private static final String HATCH = "gregtech.api.metatileentity.implementations.MTEHatch";

    private static UpgradeEntry entry(String key, EnergyHatchFamily.Kind kind, int voltage, int amperes,
        EnergyUpgradeAxis axis) {
        return EnergyHatchFamily.entry(key, kind, voltage, amperes, axis, "V" + voltage);
    }

    @Test
    public void reviewedInputTypesStayDistinctAndUnknownSubclassesOutputsAreExcluded() {
        assertEquals(
            Optional.of(EnergyHatchFamily.Kind.WIRED),
            EnergyHatchFamily.kind(EnergyHatchFamily.STANDARD, HATCH));
        assertEquals(Optional.of(EnergyHatchFamily.Kind.WIRED), EnergyHatchFamily.kind(EnergyHatchFamily.MULTI, HATCH));
        assertEquals(
            Optional.of(EnergyHatchFamily.Kind.WIRELESS),
            EnergyHatchFamily.kind(EnergyHatchFamily.WIRELESS, EnergyHatchFamily.STANDARD));
        assertEquals(
            Optional.of(EnergyHatchFamily.Kind.WIRELESS),
            EnergyHatchFamily.kind(WirelessHatchFamily.GT_MULTI, EnergyHatchFamily.MULTI));
        assertEquals(
            Optional.of(EnergyHatchFamily.Kind.WIRELESS),
            EnergyHatchFamily.kind(WirelessHatchFamily.NHU_MULTI, WirelessHatchFamily.GT_MULTI));
        assertEquals(
            Optional.of(EnergyHatchFamily.Kind.LASER),
            EnergyHatchFamily.kind(EnergyHatchFamily.LASER, EnergyHatchFamily.MULTI));
        for (String type : new String[] { "addon.CustomEnergyHatch",
            "tectech.thing.metaTileEntity.hatch.MTEHatchDynamoTunnel",
            "gregtech.api.metatileentity.implementations.MTEHatchDynamo" }) {
            assertFalse(
                EnergyHatchFamily.kind(type, EnergyHatchFamily.MULTI)
                    .isPresent());
        }
        assertFalse(
            EnergyHatchFamily.kind(EnergyHatchFamily.LASER, "addon.UnknownParent")
                .isPresent());
    }

    @Test
    public void amperageProgressionHoldsVoltageAndConnectsStandardTwoAmpWithMultiAmp() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(
                entry("wired-2", EnergyHatchFamily.Kind.WIRED, 4, 2, EnergyUpgradeAxis.AMPERAGE),
                entry("wired-4", EnergyHatchFamily.Kind.WIRED, 4, 4, EnergyUpgradeAxis.AMPERAGE),
                entry("wired-16", EnergyHatchFamily.Kind.WIRED, 4, 16, EnergyUpgradeAxis.AMPERAGE),
                entry("wrong-voltage", EnergyHatchFamily.Kind.WIRED, 5, 4, EnergyUpgradeAxis.AMPERAGE),
                entry("wireless", EnergyHatchFamily.Kind.WIRELESS, 4, 4, EnergyUpgradeAxis.AMPERAGE)));
        assertTarget("wired-4", index.detect("wired-2"));
        assertTarget("wired-16", index.detect("wired-4"));
        assertTarget("wired-2", index.detect("wired-4", UpgradeDirection.DOWNGRADE));
        assertTarget("wired-4", index.detect("wired-16", UpgradeDirection.DOWNGRADE));
    }

    @Test
    public void voltageProgressionHoldsRatedAmperageAcrossWirelessImplementations() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(
                entry("nhu-umv", EnergyHatchFamily.Kind.WIRELESS, 12, 256, EnergyUpgradeAxis.VOLTAGE),
                entry("gt-uxv", EnergyHatchFamily.Kind.WIRELESS, 13, 256, EnergyUpgradeAxis.VOLTAGE),
                entry("nhu-max", EnergyHatchFamily.Kind.WIRELESS, 14, 256, EnergyUpgradeAxis.VOLTAGE),
                entry("other-amperage", EnergyHatchFamily.Kind.WIRELESS, 13, 1024, EnergyUpgradeAxis.VOLTAGE),
                entry("laser", EnergyHatchFamily.Kind.LASER, 13, 256, EnergyUpgradeAxis.VOLTAGE)));
        assertTarget("gt-uxv", index.detect("nhu-umv"));
        assertTarget("nhu-max", index.detect("gt-uxv"));
        assertTarget("nhu-umv", index.detect("gt-uxv", UpgradeDirection.DOWNGRADE));
    }

    @Test
    public void actualTriangularLaserRegistrationsSupportBothAxesAndAllBoundaries() {
        int[] amperages = { 256, 1024, 4096, 16384, 65536, 262144, 1048576, 4194304, 16777216 };
        for (EnergyUpgradeAxis axis : new EnergyUpgradeAxis[] { EnergyUpgradeAxis.VOLTAGE,
            EnergyUpgradeAxis.AMPERAGE }) {
            List<UpgradeEntry> entries = new ArrayList<>();
            for (int i = 0; i < amperages.length; i++) {
                for (int voltage = 5 + i; voltage <= 13; voltage++)
                    entries.add(entry(voltage + ":" + i, EnergyHatchFamily.Kind.LASER, voltage, amperages[i], axis));
            }
            UpgradeIndex index = new UpgradeIndex(entries);
            for (int i = 0; i < amperages.length; i++) {
                for (int voltage = 5 + i; voltage <= 13; voltage++) {
                    for (UpgradeDirection direction : UpgradeDirection.values()) {
                        int delta = direction == UpgradeDirection.UPGRADE ? 1 : -1;
                        int nextVoltage = axis == EnergyUpgradeAxis.VOLTAGE ? voltage + delta : voltage;
                        int nextAmpIndex = axis == EnergyUpgradeAxis.AMPERAGE ? i + delta : i;
                        DetectionResult detection = index.detect(voltage + ":" + i, direction);
                        if (nextVoltage < 5 + nextAmpIndex || nextVoltage > 13
                            || nextAmpIndex < 0
                            || nextAmpIndex >= amperages.length) {
                            assertEquals(
                                direction == UpgradeDirection.UPGRADE ? DetectionResult.Status.NO_HIGHER_REGISTERED
                                    : DetectionResult.Status.NO_LOWER_REGISTERED,
                                detection.getStatus());
                        } else assertTarget(nextVoltage + ":" + nextAmpIndex, detection);
                    }
                }
            }
        }
    }

    @Test
    public void legendaryLaserUsesRegisteredUxvRatingDespiteItsTier14InternalName() {
        UpgradeEntry source = entry("ordinary", EnergyHatchFamily.Kind.LASER, 13, 16777216, EnergyUpgradeAxis.AMPERAGE);
        UpgradeEntry legendary = entry(
            "legendary-tier14-name",
            EnergyHatchFamily.Kind.LASER,
            13,
            536870912,
            EnergyUpgradeAxis.AMPERAGE);
        UpgradeIndex index = new UpgradeIndex(Arrays.asList(source, legendary));
        assertTarget(legendary.getKey(), index.detect(source.getKey()));
        assertEquals(536870912, legendary.getTier());
        assertEquals("V13 / 536870912 A", legendary.getGrade());
    }

    @Test
    public void duplicateRatingsStayAmbiguousAndInvalidRatingsAreRejected() {
        UpgradeIndex index = new UpgradeIndex(
            Arrays.asList(
                entry("source", EnergyHatchFamily.Kind.LASER, 8, 256, EnergyUpgradeAxis.AMPERAGE),
                entry("a", EnergyHatchFamily.Kind.LASER, 8, 1024, EnergyUpgradeAxis.AMPERAGE),
                entry("b", EnergyHatchFamily.Kind.LASER, 8, 1024, EnergyUpgradeAxis.AMPERAGE)));
        assertEquals(
            DetectionResult.Status.AMBIGUOUS,
            index.detect("source")
                .getStatus());
        assertEquals(
            2,
            index.detect("source")
                .getCandidates()
                .size());
        assertThrows(
            IllegalArgumentException.class,
            () -> entry("bad", EnergyHatchFamily.Kind.LASER, 8, 0, EnergyUpgradeAxis.VOLTAGE));
        assertThrows(
            IllegalArgumentException.class,
            () -> entry("bad", EnergyHatchFamily.Kind.LASER, -1, 256, EnergyUpgradeAxis.VOLTAGE));
    }

    @Test
    public void defaultAmperageFollowsNewRatingWhileManualLimitIsPreservedOrClamped() throws Exception {
        assertEquals(1024, EnergyHatchState.targetAmperes(256, 256, 1024));
        assertEquals(256, EnergyHatchState.targetAmperes(1024, 1024, 256));
        assertEquals(128, EnergyHatchState.targetAmperes(128, 256, 1024));
        assertEquals(256, EnergyHatchState.targetAmperes(512, 1024, 256));
        assertEquals(128, EnergyHatchState.targetAmperes(128, 256, 256));
        assertEquals(4, EnergyHatchState.targetAmperes(2, 2, 4));
    }

    @Test
    public void invalidSavedAmperageCannotBeTransferred() {
        for (int[] values : new int[][] { { 0, 256, 1024 }, { -1, 256, 1024 }, { 257, 256, 1024 }, { 1, 0, 1024 },
            { 1, 256, 0 } }) {
            assertEquals(
                UpgradeFailure.SPECIAL_STATE,
                assertThrows(
                    UpgradeException.class,
                    () -> EnergyHatchState.targetAmperes(values[0], values[1], values[2])).failure);
        }
    }

    @Test
    public void amperageNbtUsesCanonicalAbsenceForDefaultAndNonConfigurableTargets() {
        NBTTagCompound state = new NBTTagCompound();
        state.setString("mOwnerUuid", "keep");
        EnergyHatchState.writeAmperes(state, 128, 1024, true);
        assertEquals(128, state.getInteger("amperes"));
        EnergyHatchState.writeAmperes(state, 1024, 1024, true);
        assertFalse(state.hasKey("amperes"));
        state.setInteger("amperes", 128);
        EnergyHatchState.writeAmperes(state, 2, 2, false);
        assertFalse(state.hasKey("amperes"));
        assertEquals("keep", state.getString("mOwnerUuid"));
    }

    @Test
    public void laserMigrationKeepsOwnerTextureFacingAndConfiguredAmperageWithoutCopyingIdentity() throws Exception {
        NBTTagCompound source = new NBTTagCompound();
        source.setInteger("mID", 42);
        source.setString("mOwnerUuid", "owner");
        source.setByte("mFacing", (byte) 3);
        source.setInteger("textureIndex", 7);
        source.setInteger("amperes", 128);
        source.setLong("mStoredEnergy", 1000000);
        NBTTagCompound target = new NBTTagCompound();
        target.setInteger("mID", 100);
        long capacity = EnergyHatchState.laserCapacity(2048, 128);
        NBTTagCompound migrated = MachineStateMigration
            .migrate(source, target, MachineStateMigration.Profile.LASER, capacity);
        EnergyHatchState.writeAmperes(migrated, 128, 1024, true);
        assertEquals(100, migrated.getInteger("mID"));
        assertEquals("owner", migrated.getString("mOwnerUuid"));
        assertEquals(3, migrated.getByte("mFacing"));
        assertEquals(7, migrated.getInteger("textureIndex"));
        assertEquals(128, migrated.getInteger("amperes"));
        assertEquals(1000000, migrated.getLong("mStoredEnergy"));
        MachineStateMigration.verify(migrated, (NBTTagCompound) migrated.copy(), MachineStateMigration.Profile.LASER);
        NBTTagCompound incorrect = (NBTTagCompound) migrated.copy();
        incorrect.removeTag("amperes");
        assertEquals(
            UpgradeFailure.PLACEMENT,
            assertThrows(
                UpgradeException.class,
                () -> MachineStateMigration.verify(migrated, incorrect, MachineStateMigration.Profile.LASER)).failure);
    }

    @Test
    public void wiredAndLaserCapacityMatchNativeFormulaAndRejectLongOverflow() throws Exception {
        assertEquals(512 + 2048L * 4 * 16, EnergyHatchState.wiredCapacity(2048, 16));
        assertEquals(2048L * 24 * 256, EnergyHatchState.laserCapacity(2048, 256));
        assertEquals(
            256L * 24 * 256,
            MachineStateMigration.retainedEnergy(Long.MAX_VALUE, EnergyHatchState.laserCapacity(256, 256)));
        assertEquals(
            UpgradeFailure.SPECIAL_STATE,
            assertThrows(UpgradeException.class, () -> EnergyHatchState.laserCapacity(Long.MAX_VALUE, 256)).failure);
        assertEquals(
            UpgradeFailure.SPECIAL_STATE,
            assertThrows(UpgradeException.class, () -> EnergyHatchState.wiredCapacity(Long.MAX_VALUE, 16)).failure);
    }

    @Test
    public void changingAxisInvalidatesConfirmationEvenWhenMaterialsAndPositionsCoincide() {
        ItemStack source = new ItemStack(new Item());
        UpgradeMaterials materials = UpgradeMaterials
            .preview(Collections.singletonList(new ItemStack(new Item())), 1, true, () -> null);
        BlockPos origin = new BlockPos(0, 64, 0);
        UpgradePreview voltage = new UpgradePreview(
            origin,
            true,
            1,
            UpgradeDirection.UPGRADE,
            EnergyUpgradeAxis.VOLTAGE,
            null,
            source,
            materials,
            Collections.singletonList(origin),
            UpgradeFailure.READY);
        UpgradePreview amperage = new UpgradePreview(
            origin,
            true,
            1,
            UpgradeDirection.UPGRADE,
            EnergyUpgradeAxis.AMPERAGE,
            null,
            source,
            materials,
            Collections.singletonList(origin),
            UpgradeFailure.READY);
        assertTrue(voltage.sameSelection(voltage));
        assertFalse(voltage.sameSelection(amperage));
    }

    private static void assertTarget(String expected, DetectionResult result) {
        assertEquals(DetectionResult.Status.UNIQUE, result.getStatus());
        assertEquals(
            expected,
            result.getCandidates()
                .get(0)
                .getKey());
        assertEquals(UpgradeFailure.READY, UpgradeService.detectionFailure(result));
    }
}
