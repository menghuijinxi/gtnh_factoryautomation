package dev.gtnh.factoryautomation.gui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import dev.gtnh.factoryautomation.item.ToolSettings;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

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
}
