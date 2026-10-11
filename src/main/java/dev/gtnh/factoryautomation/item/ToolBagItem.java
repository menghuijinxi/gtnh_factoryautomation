package dev.gtnh.factoryautomation.item;

import java.util.List;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.toolbag.ToolBagContents;

public final class ToolBagItem extends Item {

    public ToolBagItem() {
        setUnlocalizedName("factoryautomation.tool_bag");
        setTextureName(FactoryAutomation.MOD_ID + ":tool_bag");
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.tabTools);
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (!world.isRemote) {
            ToolBagContents.ensureIdentity(stack);
            player.openGui(FactoryAutomation.instance, 4, world, player.inventory.currentItem, 0, 0);
        }
        return stack;
    }

    @Override
    public void onUpdate(ItemStack stack, World world, Entity entity, int slot, boolean held) {
        if (!world.isRemote && ToolBagContents.identity(stack)
            .isEmpty()) ToolBagContents.ensureIdentity(stack);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean advanced) {
        lines.add(
            StatCollector.translateToLocalFormatted(
                "factoryautomation.tool_bag.capacity",
                ToolBagContents.read(stack)
                    .occupied(),
                ToolBagContents.SIZE));
        lines.add(
            StatCollector
                .translateToLocalFormatted("factoryautomation.tool_bag.tooltip", FactoryAutomation.proxy.toolBagKey()));
        lines.add(
            StatCollector.translateToLocalFormatted(
                "factoryautomation.tool_bag.inventory_help",
                FactoryAutomation.proxy.toolBagKey()));
    }
}
