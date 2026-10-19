package dev.gtnh.factoryautomation.ae.terminal;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import org.apache.commons.lang3.tuple.ImmutablePair;

import com.glodblock.github.common.item.ItemWirelessUltraTerminal;
import com.glodblock.github.util.UltraTerminalModes;

import appeng.api.AEApi;
import appeng.api.implementations.guiobjects.IGuiItemObject;
import appeng.container.AEBaseContainer;
import appeng.helpers.WirelessTerminalGuiObject;
import appeng.util.Platform;

/** Native ultra-terminal power, binding, charging, range, magnet and restock behavior. */
public final class ItemFactoryWirelessTerminal extends ItemWirelessUltraTerminal {

    static final String INVENTORY = "faInventory";

    public ItemFactoryWirelessTerminal() {
        setUnlocalizedName("factoryautomation.factory_wireless_terminal");
        setTextureName("factoryautomation:factory_wireless_terminal");
        setCreativeTab(CreativeTabs.tabRedstone);
    }

    @Override
    public String getItemStackDisplayName(ItemStack stack) {
        return StatCollector.translateToLocal("item.factoryautomation.factory_wireless_terminal.name");
    }

    @Override
    public IGuiItemObject getGuiObject(ItemStack stack, World world, EntityPlayer player, int x, int y, int z) {
        if (y == 5 || stack.hasTagCompound() && stack.getTagCompound()
            .getBoolean(INVENTORY) && y == Integer.MIN_VALUE) return new WirelessTerminalGuiObject(
                AEApi.instance()
                    .registries()
                    .wireless()
                    .getWirelessTerminalHandler(stack),
                stack,
                player,
                world,
                x,
                y,
                z);
        return super.getGuiObject(stack, world, player, x, y, z);
    }

    @Override
    public void openGui(ItemStack stack, World world, EntityPlayer player, Object mode) {
        if (!world.isRemote) openTerminal(stack, player, TerminalPreferences.lastMode(player), Integer.MIN_VALUE);
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (player.isSneaking()) {
            if (!world.isRemote) {
                TerminalMode[] modes = TerminalMode.values();
                TerminalMode next = modes[(TerminalPreferences.lastMode(player)
                    .ordinal() + 1) % modes.length];
                TerminalPreferences.remember(player, next);
                prepareStack(stack, next);
                player.inventory.markDirty();
            }
            return stack;
        }
        return super.onItemRightClick(stack, world, player);
    }

    @Override
    public void switchTerminal(EntityPlayer player, ImmutablePair<Integer, ItemStack> terminal,
        UltraTerminalModes mode) {
        if (player.worldObj.isRemote || terminal == null || terminal.getRight() == null) return;
        ItemStack stack = terminal.getRight();
        if (AEApi.instance()
            .registries()
            .wireless()
            .performCheck(stack, player))
            openTerminal(
                stack,
                player,
                mode == null ? TerminalPreferences.lastMode(player) : TerminalMode.values()[mode.ordinal()],
                terminal.getLeft());
    }

    private static void prepareStack(ItemStack stack, TerminalMode mode) {
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        // These native item tags select the GUI host, while the preference belongs to the player.
        stack.getTagCompound()
            .setBoolean(INVENTORY, mode == TerminalMode.INVENTORY);
        setMode(
            stack,
            mode == TerminalMode.INVENTORY ? UltraTerminalModes.CRAFTING : UltraTerminalModes.VALUES[mode.ordinal()]);
    }

    private static void openTerminal(ItemStack stack, EntityPlayer player, TerminalMode mode, int slot) {
        prepareStack(stack, mode);
        if (player.openContainer instanceof AEBaseContainer container)
            container.setSwitchAbleGuiNext(mode == TerminalMode.INVENTORY ? 5 : mode.ordinal());
        player.inventory.markDirty();
        // A fresh open has no AE container mode parameter; sync its native host tags before the GUI packet.
        player.inventoryContainer.detectAndSendChanges();
        Platform.openGUI(player, null, null, mode.gui, slot);
    }
}
