package dev.gtnh.factoryautomation.item;

import java.util.List;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import appeng.api.config.Upgrades;
import appeng.api.implementations.items.IUpgradeModule;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.ae.CategoryCardSettings;
import dev.gtnh.factoryautomation.ae.ItemCategory;

public final class CategoryFilterCardItem extends Item implements IUpgradeModule {

    public CategoryFilterCardItem() {
        setUnlocalizedName("factoryautomation.category_card");
        setTextureName(FactoryAutomation.MOD_ID + ":category_card");
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.tabTools);
    }

    @Override
    public Upgrades getType(ItemStack stack) {
        // AE's fixed enum has no addon entry. Share its exclusive filter slot; our late mixin replaces
        // only this card's filtering, preserving the normal card and AE's powered extraction path.
        return Upgrades.ORE_FILTER;
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (!world.isRemote) player.openGui(FactoryAutomation.instance, 2, world, 0, 0, 0);
        return stack;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean advanced) {
        lines.add(StatCollector.translateToLocal("factoryautomation.category_card.use"));
        lines.add(StatCollector.translateToLocal("factoryautomation.category_card.install"));
        int selected = CategoryCardSettings.read(stack);
        if (selected == 0) lines.add(StatCollector.translateToLocal("factoryautomation.category_card.empty"));
        for (ItemCategory category : ItemCategory.SELECTABLE) {
            if ((selected & category.bit()) != 0)
                lines.add("\u00a7b" + StatCollector.translateToLocal(category.translationKey()));
        }
    }
}
