package dev.gtnh.factoryautomation.ae.terminal;

import static org.junit.Assert.*;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.config.Settings;
import appeng.api.config.SortDir;
import appeng.api.config.SortOrder;
import appeng.api.config.ViewItems;
import appeng.api.util.IConfigManager;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class TerminalPreferencesTest {

    @BeforeClass
    public static void initializeVanilla() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
    }

    @Test
    public void anotherPlayersViewChangesDoNotChangeExistingOrReopenedInventory() throws Exception {
        EntityPlayer first = ToolBagTestItems.player();
        EntityPlayer second = ToolBagTestItems.player();
        IConfigManager a = TerminalPreferences.inventoryView(first);
        IConfigManager b = TerminalPreferences.inventoryView(second);
        b.putSetting(Settings.SORT_BY, SortOrder.AMOUNT);
        b.putSetting(Settings.VIEW_MODE, ViewItems.CRAFTABLE);
        b.putSetting(Settings.SORT_DIRECTION, SortDir.DESCENDING);

        assertDefaultView(a);
        assertDefaultView(TerminalPreferences.inventoryView(first));
        IConfigManager reopened = TerminalPreferences.inventoryView(second);
        assertEquals(SortOrder.AMOUNT, reopened.getSetting(Settings.SORT_BY));
        assertEquals(ViewItems.CRAFTABLE, reopened.getSetting(Settings.VIEW_MODE));
        assertEquals(SortDir.DESCENDING, reopened.getSetting(Settings.SORT_DIRECTION));
        assertNotSame(b, reopened);
    }

    @Test
    public void nativePlayerPersistedDataRestoresInventoryViewWithoutOverwritingTerminalMode() throws Exception {
        EntityPlayer player = ToolBagTestItems.player();
        TerminalPreferences.remember(player, TerminalMode.EXPANDED);
        TerminalPreferences.inventoryView(player)
            .putSetting(Settings.SORT_BY, SortOrder.MOD);
        EntityPlayer reloaded = ToolBagTestItems.player();
        reloaded.getEntityData()
            .setTag(
                EntityPlayer.PERSISTED_NBT_TAG,
                player.getEntityData()
                    .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
                    .copy());

        assertEquals(
            SortOrder.MOD,
            TerminalPreferences.inventoryView(reloaded)
                .getSetting(Settings.SORT_BY));
        assertEquals(TerminalMode.EXPANDED, TerminalPreferences.lastMode(reloaded));
    }

    @Test
    public void missingIndividualSettingsKeepStableDefaults() throws Exception {
        EntityPlayer player = ToolBagTestItems.player();
        NBTTagCompound saved = new NBTTagCompound();
        saved.setString("SORT_BY", "AMOUNT");
        NBTTagCompound persisted = new NBTTagCompound();
        persisted.setTag("factoryautomation.inventoryView", saved);
        player.getEntityData()
            .setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);

        IConfigManager restored = TerminalPreferences.inventoryView(player);
        assertEquals(SortOrder.AMOUNT, restored.getSetting(Settings.SORT_BY));
        assertEquals(ViewItems.ALL, restored.getSetting(Settings.VIEW_MODE));
        assertEquals(SortDir.ASCENDING, restored.getSetting(Settings.SORT_DIRECTION));
    }

    private static void assertDefaultView(IConfigManager config) {
        assertEquals(SortOrder.NAME, config.getSetting(Settings.SORT_BY));
        assertEquals(ViewItems.ALL, config.getSetting(Settings.VIEW_MODE));
        assertEquals(SortDir.ASCENDING, config.getSetting(Settings.SORT_DIRECTION));
    }
}
