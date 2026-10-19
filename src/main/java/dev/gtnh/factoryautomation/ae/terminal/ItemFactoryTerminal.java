package dev.gtnh.factoryautomation.ae.terminal;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import appeng.api.AEApi;
import appeng.api.parts.IPartItem;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Placement, inventory rendering and wrench removal use AE's normal cable-bus part implementation. */
public final class ItemFactoryTerminal extends Item implements IPartItem {

    public ItemFactoryTerminal() {
        setUnlocalizedName("factoryautomation.factory_terminal");
        setCreativeTab(CreativeTabs.tabRedstone);
        AEApi.instance()
            .partHelper()
            .setItemBusRenderer(this);
    }

    @Override
    public PartFactoryTerminal createPartFromItemStack(ItemStack stack) {
        return new PartFactoryTerminal(stack);
    }

    @Override
    public boolean onItemUse(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        return AEApi.instance()
            .partHelper()
            .placeBus(stack, x, y, z, side, player, world);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getSpriteNumber() {
        return 0;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister registry) {
        itemIcon = registry.registerIcon("appliedenergistics2:ItemPart.CraftingTerminal");
    }
}
