package dev.gtnh.factoryautomation.item;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import dev.gtnh.factoryautomation.upgrade.UpgradeDirection;

public class ToolSettingsTest {

    @Test
    public void oldAndNewToolsDefaultToConfirmedUpgradeAndLivePreview() {
        ToolSettings settings = ToolSettings.read(null);
        assertTrue(settings.confirm());
        assertTrue(settings.preview());
        assertTrue(settings.connected());
        assertEquals(UpgradeDirection.UPGRADE, settings.direction());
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
}
