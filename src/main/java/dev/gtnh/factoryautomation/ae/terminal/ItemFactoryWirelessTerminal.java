package dev.gtnh.factoryautomation.ae.terminal;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import org.apache.commons.lang3.tuple.ImmutablePair;

import com.glodblock.github.common.item.ItemWirelessUltraTerminal;
import com.glodblock.github.util.UltraTerminalModes;

import appeng.api.AEApi;
import appeng.api.implementations.guiobjects.IGuiItemObject;
import appeng.container.AEBaseContainer;
import appeng.core.sync.GuiBridge;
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
        if (stack.hasTagCompound() && stack.getTagCompound()
            .getBoolean(INVENTORY)) {
            if (player.openContainer instanceof AEBaseContainer container) container.setSwitchAbleGuiNext(5);
            Platform.openGUI(player, null, null, GuiBridge.GUI_ME);
        } else super.openGui(stack, world, player, mode);
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (player.isSneaking() && stack.hasTagCompound()) stack.getTagCompound()
            .removeTag(INVENTORY);
        return super.onItemRightClick(stack, world, player);
    }

    @Override
    public void switchTerminal(EntityPlayer player, ImmutablePair<Integer, ItemStack> terminal,
        UltraTerminalModes mode) {
        if (terminal != null && terminal.getRight() != null
            && terminal.getRight()
                .hasTagCompound())
            terminal.getRight()
                .getTagCompound()
                .removeTag(INVENTORY);
        super.switchTerminal(player, terminal, mode);
    }
}
