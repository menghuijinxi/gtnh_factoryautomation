package dev.gtnh.factoryautomation.gui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import dev.gtnh.factoryautomation.item.ToolSettings;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import dev.gtnh.factoryautomation.upgrade.EnergyUpgradeAxis;

public class ContainerSettingsTest {

    @Test
    public void settingsSyncPreservesRadiusWhenFlagsArriveAfterIt() {
        ContainerSettings container = new ContainerSettings();
        container.updateProgressBar(1, 4);
        container.updateProgressBar(0, 0);
        assertEquals(
            4,
            container.settings()
                .chainRadius());
        assertFalse(
            container.settings()
                .connected());
        container.updateProgressBar(1, 2);
        assertEquals(
            0,
            container.settings()
                .flags());
        assertEquals(
            2,
            container.settings()
                .chainRadius());
    }

    @Test
    public void clientCannotExecuteSettingsActionsLocally() {
        ContainerSettings container = new ContainerSettings();
        assertFalse(container.enchantItem(null, ContainerSettings.RADIUS_INCREASE));
        assertEquals(
            ToolSettings.DEFAULT,
            container.settings()
                .flags());
        assertEquals(
            1,
            container.settings()
                .chainRadius());
    }

    @Test
    public void upgradeSyncKeepsRadiusSeparateFromAllMaterialCounts() {
        ContainerUpgrade container = new ContainerUpgrade(new BlockPos(0, 64, 0));
        container.updateProgressBar(40, 5);
        container.updateProgressBar(39, 23);
        container.updateProgressBar(8, 12);
        assertEquals(5, container.chainRadius());
        assertEquals(23, container.materialCount(31));
        assertEquals(12, container.materialCount(0));
    }

    @Test
    public void axisSyncDoesNotOverwriteRadiusMaterialCountsOrOtherSettings() {
        ContainerSettings settings = new ContainerSettings();
        settings.updateProgressBar(1, 4);
        settings.updateProgressBar(0, ToolSettings.DEFAULT | ToolSettings.AMPERAGE);
        assertEquals(
            EnergyUpgradeAxis.AMPERAGE,
            settings.settings()
                .energyAxis());
        assertEquals(
            4,
            settings.settings()
                .chainRadius());
        ContainerUpgrade upgrade = new ContainerUpgrade(new BlockPos(0, 64, 0));
        upgrade.updateProgressBar(40, 5);
        upgrade.updateProgressBar(8, 23);
        upgrade.updateProgressBar(41, 1);
        assertEquals(EnergyUpgradeAxis.AMPERAGE, upgrade.energyAxis());
        assertEquals(5, upgrade.chainRadius());
        assertEquals(23, upgrade.materialCount(0));
    }

    @Test
    public void connectionActionSyncIsSeparateFromDirectionRadiusAndCounts() {
        ContainerSettings settings = new ContainerSettings();
        settings.updateProgressBar(0, ToolSettings.DEFAULT | ToolSettings.CONNECTION);
        settings.updateProgressBar(1, 3);
        assertEquals(
            EnergyUpgradeAxis.CONNECTION,
            settings.settings()
                .energyAxis());
        assertEquals(
            3,
            settings.settings()
                .chainRadius());
        ContainerUpgrade upgrade = new ContainerUpgrade(new BlockPos(0, 64, 0));
        upgrade.updateProgressBar(41, 2);
        upgrade.updateProgressBar(5, 1);
        upgrade.updateProgressBar(40, 3);
        upgrade.updateProgressBar(8, 4);
        assertEquals(EnergyUpgradeAxis.CONNECTION, upgrade.energyAxis());
        assertEquals(
            "factoryautomation.mode.switch",
            upgrade.energyAxis()
                .operationKey(upgrade.direction()));
        assertEquals(3, upgrade.chainRadius());
        assertEquals(4, upgrade.materialCount(0));
    }

    @Test
    public void penetrationSyncSurvivesFlagsRadiusAndOutOfOrderUpdates() {
        ContainerSettings container = new ContainerSettings();
        container.updateProgressBar(2, 3);
        container.updateProgressBar(1, 5);
        container.updateProgressBar(0, ToolSettings.DEFAULT | ToolSettings.DOWNGRADE | ToolSettings.CONNECTION);
        assertEquals(
            3,
            container.settings()
                .penetration());
        assertEquals(
            5,
            container.settings()
                .chainRadius());
        assertEquals(
            EnergyUpgradeAxis.CONNECTION,
            container.settings()
                .energyAxis());
        container.updateProgressBar(2, 0);
        assertEquals(
            0,
            container.settings()
                .penetration());
        assertEquals(
            5,
            container.settings()
                .chainRadius());
        assertFalse(container.enchantItem(null, ContainerSettings.PENETRATION_INCREASE));
        assertFalse(container.enchantItem(null, ContainerSettings.PENETRATION_DECREASE));
        assertEquals(
            0,
            container.settings()
                .penetration());
    }
}
