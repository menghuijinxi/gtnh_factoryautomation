package dev.gtnh.factoryautomation.item;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import dev.gtnh.factoryautomation.upgrade.EnergyUpgradeAxis;
import dev.gtnh.factoryautomation.upgrade.UpgradeDirection;

public class ToolSettingsTest {

    @Test
    public void oldAndNewToolsDefaultToConfirmedUpgradeAndLivePreview() {
        ToolSettings settings = ToolSettings.read(null);
        assertTrue(settings.confirm());
        assertTrue(settings.preview());
        assertTrue(settings.connected());
        assertEquals(UpgradeDirection.UPGRADE, settings.direction());
        assertEquals(EnergyUpgradeAxis.VOLTAGE, settings.energyAxis());
        assertEquals(0, settings.penetration());
    }

    @Test
    public void togglingConfirmationPreservesPreviewModeAndScope() {
        ToolSettings settings = new ToolSettings(ToolSettings.DEFAULT).toggle(ToolSettings.CONFIRM);
        assertFalse(settings.confirm());
        assertTrue(settings.preview());
        assertTrue(settings.connected());
        assertEquals(UpgradeDirection.UPGRADE, settings.direction());
        assertEquals(
            ToolSettings.DEFAULT,
            settings.toggle(ToolSettings.CONFIRM)
                .flags());
    }

    @Test
    public void rememberedSingleBlockScopeSurvivesChangingModeAndPreview() {
        ToolSettings settings = new ToolSettings(ToolSettings.DEFAULT).withConnected(false)
            .toggle(ToolSettings.DOWNGRADE)
            .toggle(ToolSettings.PREVIEW);
        assertFalse(settings.connected());
        assertFalse(settings.preview());
        assertTrue(settings.confirm());
        assertEquals(UpgradeDirection.DOWNGRADE, settings.direction());
    }

    @Test
    public void settingsPersistToOneToolWithoutChangingOthersOrUnrelatedNbt() {
        ItemStack first = new ItemStack(new Item());
        ItemStack second = new ItemStack(new Item());
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setString("OtherMod", "keep");
        first.setTagCompound(nbt);
        ToolSettings settings = new ToolSettings(ToolSettings.DEFAULT).toggle(ToolSettings.DOWNGRADE)
            .toggle(ToolSettings.CONFIRM)
            .withConnected(false);
        settings.write(first);
        assertEquals(
            settings.flags(),
            ToolSettings.read(first)
                .flags());
        assertEquals(
            "keep",
            first.getTagCompound()
                .getString("OtherMod"));
        assertEquals(
            ToolSettings.DEFAULT,
            ToolSettings.read(second)
                .flags());
    }

    @Test
    public void allOffIsAValidSavedValueRatherThanMissingDefaults() {
        ItemStack tool = new ItemStack(new Item());
        new ToolSettings(0).write(tool);
        assertEquals(
            0,
            ToolSettings.read(tool)
                .flags());
    }

    @Test
    public void legacyToolWithoutRadiusTagRetainsItsModeAndUsesFaceAdjacency() {
        ItemStack tool = new ItemStack(new Item());
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setInteger("FactoryAutomationSettings", ToolSettings.DOWNGRADE);
        tool.setTagCompound(nbt);
        ToolSettings settings = ToolSettings.read(tool);
        assertEquals(1, settings.chainRadius());
        assertFalse(settings.connected());
        assertEquals(UpgradeDirection.DOWNGRADE, settings.direction());
    }

    @Test
    public void radiusPersistsOnItsOwnToolAndSurvivesAllSettingChanges() {
        ItemStack tool = new ItemStack(new Item());
        ToolSettings settings = new ToolSettings(ToolSettings.DEFAULT).withChainRadius(3)
            .toggle(ToolSettings.CONFIRM)
            .toggle(ToolSettings.PREVIEW)
            .toggle(ToolSettings.DOWNGRADE)
            .withConnected(false);
        settings.write(tool);
        assertEquals(
            3,
            ToolSettings.read(tool)
                .chainRadius());
        assertEquals(
            settings.flags(),
            ToolSettings.read(tool)
                .flags());
        assertEquals(
            1,
            ToolSettings.read(new ItemStack(new Item()))
                .chainRadius());
    }

    @Test
    public void corruptNbtAndOutOfRangeAdjustmentsAreClamped() {
        ItemStack tool = new ItemStack(new Item());
        NBTTagCompound nbt = new NBTTagCompound();
        tool.setTagCompound(nbt);
        nbt.setInteger("FactoryAutomationChainRadius", Integer.MAX_VALUE);
        assertEquals(
            8,
            ToolSettings.read(tool)
                .chainRadius());
        nbt.setInteger("FactoryAutomationChainRadius", Integer.MIN_VALUE);
        assertEquals(
            1,
            ToolSettings.read(tool)
                .chainRadius());
        assertEquals(
            1,
            new ToolSettings(ToolSettings.DEFAULT).withChainRadius(0)
                .chainRadius());
        assertEquals(
            8,
            new ToolSettings(ToolSettings.DEFAULT).withChainRadius(9)
                .chainRadius());
    }

    @Test
    public void energyAxisPersistsAndSurvivesRadiusScopeAndOtherFlags() {
        ItemStack tool = new ItemStack(new Item());
        ToolSettings settings = new ToolSettings(ToolSettings.DEFAULT).toggle(ToolSettings.AMPERAGE)
            .withChainRadius(5)
            .withConnected(false)
            .toggle(ToolSettings.DOWNGRADE)
            .toggle(ToolSettings.PREVIEW);
        settings.write(tool);
        ToolSettings loaded = ToolSettings.read(tool);
        assertEquals(EnergyUpgradeAxis.AMPERAGE, loaded.energyAxis());
        assertEquals(5, loaded.chainRadius());
        assertEquals(UpgradeDirection.DOWNGRADE, loaded.direction());
        assertFalse(loaded.connected());
        assertEquals(
            EnergyUpgradeAxis.VOLTAGE,
            loaded.toggle(ToolSettings.AMPERAGE)
                .energyAxis());
        assertEquals(
            EnergyUpgradeAxis.VOLTAGE,
            ToolSettings.read(new ItemStack(new Item()))
                .energyAxis());
    }

    @Test
    public void energyActionCyclesThreeWaysAndOldAmperageToolsKeepTheirMeaning() {
        ToolSettings original = new ToolSettings(ToolSettings.DEFAULT).withChainRadius(4)
            .withConnected(false)
            .toggle(ToolSettings.DOWNGRADE);
        ToolSettings amperage = original.cycleEnergyAxis();
        assertEquals(EnergyUpgradeAxis.AMPERAGE, amperage.energyAxis());
        ToolSettings connection = amperage.cycleEnergyAxis();
        assertEquals(EnergyUpgradeAxis.CONNECTION, connection.energyAxis());
        assertEquals(0, connection.flags() & ToolSettings.AMPERAGE);
        ItemStack tool = new ItemStack(new Item());
        connection.write(tool);
        assertEquals(
            EnergyUpgradeAxis.CONNECTION,
            ToolSettings.read(tool)
                .energyAxis());
        assertEquals(
            4,
            ToolSettings.read(tool)
                .chainRadius());
        assertEquals(
            UpgradeDirection.DOWNGRADE,
            ToolSettings.read(tool)
                .direction());
        assertFalse(
            ToolSettings.read(tool)
                .connected());
        assertEquals(
            original.flags(),
            connection.cycleEnergyAxis()
                .flags());
        assertEquals(EnergyUpgradeAxis.AMPERAGE, new ToolSettings(ToolSettings.AMPERAGE).energyAxis());
        assertEquals(
            ToolSettings.CONNECTION,
            new ToolSettings(ToolSettings.CONNECTION | ToolSettings.AMPERAGE).flags());
    }

    @Test
    public void penetrationPersistsAndSurvivesEveryOtherSettingChange() {
        ItemStack tool = new ItemStack(new Item());
        ToolSettings settings = new ToolSettings(ToolSettings.DEFAULT).withPenetration(3)
            .withChainRadius(5)
            .withConnected(false)
            .toggle(ToolSettings.CONFIRM)
            .toggle(ToolSettings.PREVIEW)
            .toggle(ToolSettings.DOWNGRADE)
            .cycleEnergyAxis();
        settings.write(tool);
        ToolSettings loaded = ToolSettings.read(tool.copy());
        assertEquals(3, loaded.penetration());
        assertEquals(5, loaded.chainRadius());
        assertEquals(settings.flags(), loaded.flags());
        assertEquals(
            0,
            ToolSettings.read(new ItemStack(new Item()))
                .penetration());
        assertEquals(
            0,
            loaded.withPenetration(0)
                .penetration());
    }

    @Test
    public void missingOrCorruptPenetrationUsesAValidBoundedValue() {
        ItemStack tool = new ItemStack(new Item());
        new ToolSettings(ToolSettings.DOWNGRADE, 4).write(tool);
        tool.getTagCompound()
            .removeTag("FactoryAutomationPenetration");
        assertEquals(
            0,
            ToolSettings.read(tool)
                .penetration());
        assertEquals(
            4,
            ToolSettings.read(tool)
                .chainRadius());
        assertEquals(
            UpgradeDirection.DOWNGRADE,
            ToolSettings.read(tool)
                .direction());
        tool.getTagCompound()
            .setInteger("FactoryAutomationPenetration", Integer.MAX_VALUE);
        assertEquals(
            ToolSettings.MAX_PENETRATION,
            ToolSettings.read(tool)
                .penetration());
        tool.getTagCompound()
            .setInteger("FactoryAutomationPenetration", Integer.MIN_VALUE);
        assertEquals(
            0,
            ToolSettings.read(tool)
                .penetration());
    }
}
