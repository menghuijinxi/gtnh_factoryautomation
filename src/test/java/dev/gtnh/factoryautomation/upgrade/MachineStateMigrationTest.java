package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.Test;

public class MachineStateMigrationTest {

    private static NBTTagCompound original() {
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setInteger("mID", 123);
        nbt.setString("mOwnerUuid", "63571a0d-8d45-4d74-9dc9-12441c70b895");
        nbt.setString("mOwnerName", "Owner");
        nbt.setShort("mFacing", (short) 3);
        nbt.setLong("mStoredEnergy", 9876543210L);
        nbt.setByte("mColor", (byte) 4);
        nbt.setBoolean("mLockUpgrade", true);
        nbt.setBoolean("mWorks", true);
        nbt.setInteger("texturePage", 2);
        nbt.setInteger("textureIndex", 17);
        return nbt;
    }

    private static NBTTagCompound defaults() {
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setInteger("mID", 987);
        nbt.setLong("mStoredEnergy", 0);
        nbt.setInteger("texturePage", 0);
        nbt.setInteger("textureIndex", 0);
        return nbt;
    }

    @Test
    public void wirelessSingleRetainsAccountEnergyFacingAndCasingWithoutCopyingMachineId() throws Exception {
        NBTTagCompound source = original();
        NBTTagCompound migrated = MachineStateMigration
            .migrate(source, defaults(), MachineStateMigration.Profile.HATCH, Long.MAX_VALUE);
        MachineStateMigration.verify(source, migrated, MachineStateMigration.Profile.HATCH);
        assertEquals(987, migrated.getInteger("mID"));
        assertEquals(source.getString("mOwnerUuid"), migrated.getString("mOwnerUuid"));
        assertEquals("Owner", migrated.getString("mOwnerName"));
        assertEquals(9876543210L, migrated.getLong("mStoredEnergy"));
        assertEquals(3, migrated.getShort("mFacing"));
        assertEquals(4, migrated.getByte("mColor"));
        assertTrue(migrated.getBoolean("mLockUpgrade"));
        assertTrue(migrated.getBoolean("mWorks"));
        assertEquals(2, migrated.getInteger("texturePage"));
        assertEquals(17, migrated.getInteger("textureIndex"));
    }

    @Test
    public void multiAmpSettingSurvivesUpgradeAndDowngrade() throws Exception {
        NBTTagCompound source = original();
        source.setInteger("amperes", 3);
        NBTTagCompound high = MachineStateMigration
            .migrate(source, defaults(), MachineStateMigration.Profile.WIRELESS_MULTI, Long.MAX_VALUE);
        MachineStateMigration.verify(source, high, MachineStateMigration.Profile.WIRELESS_MULTI);
        NBTTagCompound low = MachineStateMigration
            .migrate(high, defaults(), MachineStateMigration.Profile.WIRELESS_MULTI, Long.MAX_VALUE);
        MachineStateMigration.verify(high, low, MachineStateMigration.Profile.WIRELESS_MULTI);
        assertEquals(3, high.getInteger("amperes"));
        assertEquals(3, low.getInteger("amperes"));
    }

    @Test
    public void defaultAmperageRemainsAbsentAndUnrelatedFieldsAreNotImported() throws Exception {
        NBTTagCompound source = original();
        source.setString("owner_uuid", "runtime-cache");
        source.setLong("GlobalEnergy", Long.MAX_VALUE);
        source.setBoolean("mActive", true);
        source.setInteger("mProgresstime", 20);
        source.setString("inventory", "old-items");
        NBTTagCompound migrated = MachineStateMigration
            .migrate(source, defaults(), MachineStateMigration.Profile.WIRELESS_MULTI, Long.MAX_VALUE);
        for (String key : new String[] { "amperes", "owner_uuid", "GlobalEnergy", "mActive", "mProgresstime",
            "inventory" }) {
            assertFalse(key, migrated.hasKey(key));
        }
    }

    @Test
    public void mutationDoesNotChangeSavedSourceOrPrototypeDefaults() throws Exception {
        NBTTagCompound source = original();
        NBTTagCompound target = defaults();
        NBTTagCompound migrated = MachineStateMigration
            .migrate(source, target, MachineStateMigration.Profile.HATCH, Long.MAX_VALUE);
        migrated.setLong("mStoredEnergy", 1);
        migrated.setInteger("mID", 2);
        assertEquals(9876543210L, source.getLong("mStoredEnergy"));
        assertEquals(123, source.getInteger("mID"));
        assertEquals(0, target.getLong("mStoredEnergy"));
        assertEquals(987, target.getInteger("mID"));
    }

    @Test
    public void lostOwnerEnergyOrAmperageFailsPostLoadVerification() throws Exception {
        for (String key : new String[] { "mOwnerUuid", "mStoredEnergy", "textureIndex", "amperes" }) {
            NBTTagCompound source = original();
            source.setInteger("amperes", 3);
            NBTTagCompound migrated = MachineStateMigration
                .migrate(source, defaults(), MachineStateMigration.Profile.WIRELESS_MULTI, Long.MAX_VALUE);
            migrated.removeTag(key);
            UpgradeException error = assertThrows(
                UpgradeException.class,
                () -> MachineStateMigration.verify(source, migrated, MachineStateMigration.Profile.WIRELESS_MULTI));
            assertEquals(UpgradeFailure.PLACEMENT, error.failure);
        }
    }

    @Test
    public void basicMachineAndTransformerProfilesKeepTheirOriginalSettingsRules() throws Exception {
        NBTTagCompound source = original();
        source.setBoolean("mItemTransfer", true);
        source.setInteger("amperes", 3);
        NBTTagCompound basic = MachineStateMigration
            .migrate(source, defaults(), MachineStateMigration.Profile.BASIC, Long.MAX_VALUE);
        MachineStateMigration.verify(source, basic, MachineStateMigration.Profile.BASIC);
        assertTrue(basic.getBoolean("mItemTransfer"));
        assertEquals(0, basic.getInteger("textureIndex"));
        assertFalse(basic.hasKey("amperes"));
        NBTTagCompound transformer = MachineStateMigration
            .migrate(source, defaults(), MachineStateMigration.Profile.BASE, Long.MAX_VALUE);
        MachineStateMigration.verify(source, transformer, MachineStateMigration.Profile.BASE);
        assertFalse(transformer.hasKey("mItemTransfer"));
        assertEquals(0, transformer.getInteger("texturePage"));
        assertFalse(transformer.hasKey("amperes"));
    }

    @Test
    public void excessEnergyIsDiscardedDuringReplacementForEverySupportedProfile() throws Exception {
        for (MachineStateMigration.Profile profile : MachineStateMigration.Profile.values()) {
            NBTTagCompound source = original();
            source.setInteger("amperes", 3);
            NBTTagCompound migrated = MachineStateMigration.migrate(source, defaults(), profile, 1000);
            assertEquals(1000, migrated.getLong("mStoredEnergy"));
            MachineStateMigration.verify(migrated, (NBTTagCompound) migrated.copy(), profile);
            assertEquals(9876543210L, source.getLong("mStoredEnergy"));
            assertEquals(source.getString("mOwnerUuid"), migrated.getString("mOwnerUuid"));
            NBTTagCompound incorrect = (NBTTagCompound) migrated.copy();
            incorrect.setLong("mStoredEnergy", 0);
            assertEquals(
                UpgradeFailure.PLACEMENT,
                assertThrows(
                    UpgradeException.class,
                    () -> MachineStateMigration.verify(migrated, incorrect, profile)).failure);
        }
    }

    @Test
    public void replacementKeepsEnergyWithinCapacityAndWorksAtLongLimits() throws Exception {
        assertEquals(0, MachineStateMigration.retainedEnergy(0, 1000));
        assertEquals(999, MachineStateMigration.retainedEnergy(999, 1000));
        assertEquals(1000, MachineStateMigration.retainedEnergy(1000, 1000));
        assertEquals(Long.MAX_VALUE - 1, MachineStateMigration.retainedEnergy(Long.MAX_VALUE, Long.MAX_VALUE - 1));
        assertEquals(Long.MAX_VALUE, MachineStateMigration.retainedEnergy(Long.MAX_VALUE, Long.MAX_VALUE));
    }

    @Test
    public void unpoweredMufflersRetainFacingColorOwnerAndCasingAtZeroEuCapacity() throws Exception {
        NBTTagCompound source = original();
        source.setLong("mStoredEnergy", 0);
        source.setBoolean("mActive", true);
        NBTTagCompound migrated = MachineStateMigration
            .migrate(source, defaults(), MachineStateMigration.Profile.MUFFLER, 0);
        MachineStateMigration.verify(source, migrated, MachineStateMigration.Profile.MUFFLER);
        assertEquals(0, migrated.getLong("mStoredEnergy"));
        assertEquals(987, migrated.getInteger("mID"));
        assertEquals(3, migrated.getShort("mFacing"));
        assertEquals(4, migrated.getByte("mColor"));
        assertEquals(17, migrated.getInteger("textureIndex"));
        assertEquals(source.getString("mOwnerUuid"), migrated.getString("mOwnerUuid"));
        assertTrue(migrated.getBoolean("mActive"));
        for (MachineStateMigration.Profile profile : MachineStateMigration.Profile.values()) {
            if (profile == MachineStateMigration.Profile.MUFFLER) continue;
            assertThrows(UpgradeException.class, () -> MachineStateMigration.retainedEnergy(0, 0, profile));
        }
        assertThrows(
            UpgradeException.class,
            () -> MachineStateMigration.retainedEnergy(1, 0, MachineStateMigration.Profile.MUFFLER));
        assertThrows(
            UpgradeException.class,
            () -> MachineStateMigration.retainedEnergy(0, -1, MachineStateMigration.Profile.MUFFLER));
    }

    @Test
    public void advancedMufflerFilterInventoryAndWearSurviveWithoutCopyingIdentity() throws Exception {
        NBTTagCompound source = original();
        source.setLong("mStoredEnergy", 0);
        NBTTagCompound filter = new NBTTagCompound();
        filter.setInteger("IntSlot", 0);
        filter.setByte("Count", (byte) 1);
        filter.setShort("id", (short) 2000);
        filter.setShort("Damage", (short) 1);
        NBTTagCompound wear = new NBTTagCompound();
        wear.setLong("Damage", 321);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("AirFilter", wear);
        filter.setTag("tag", tag);
        NBTTagList inventory = new NBTTagList();
        inventory.appendTag(filter);
        source.setTag("Inventory", inventory);
        NBTTagCompound migrated = MachineStateMigration
            .migrate(source, defaults(), MachineStateMigration.Profile.MUFFLER, 0);
        MachineStateMigration.verify(source, migrated, MachineStateMigration.Profile.MUFFLER);
        assertEquals(inventory, migrated.getTag("Inventory"));
        NBTTagCompound roundTrip = new NBTTagCompound();
        roundTrip.setTag("Inventory", migrated.getTag("Inventory"));
        assertEquals(
            321,
            roundTrip.getTagList("Inventory", 10)
                .getCompoundTagAt(0)
                .getCompoundTag("tag")
                .getCompoundTag("AirFilter")
                .getLong("Damage"));
        migrated.getTagList("Inventory", 10)
            .getCompoundTagAt(0)
            .setByte("Count", (byte) 2);
        assertEquals(
            1,
            inventory.getCompoundTagAt(0)
                .getByte("Count"));
        assertThrows(
            UpgradeException.class,
            () -> MachineStateMigration.verify(source, migrated, MachineStateMigration.Profile.MUFFLER));
        assertEquals(987, migrated.getInteger("mID"));
        NBTTagCompound powered = MachineStateMigration
            .migrate(source, defaults(), MachineStateMigration.Profile.HATCH, 1000);
        assertFalse(powered.hasKey("Inventory"));
    }

    @Test
    public void nativeMufflerImplementationsAreExplicitlySupported() throws ClassNotFoundException {
        ClassLoader loader = getClass().getClassLoader();
        assertTrue(
            MachineStateAdapter
                .supports(Class.forName("gregtech.api.metatileentity.implementations.MTEHatchMuffler", false, loader)));
        assertTrue(
            MachineStateAdapter.supports(
                Class.forName(
                    "gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchMufflerAdvanced",
                    false,
                    loader)));
        assertFalse(MachineStateAdapter.supports(Object.class));
    }
}
