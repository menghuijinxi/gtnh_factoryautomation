package dev.gtnh.factoryautomation.item;

import java.util.List;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import dev.gtnh.factoryautomation.upgrade.PenetratingTarget;
import dev.gtnh.factoryautomation.upgrade.UpgradeFailure;
import dev.gtnh.factoryautomation.upgrade.UpgradePreview;
import dev.gtnh.factoryautomation.upgrade.UpgradeService;

public final class FactoryCommandItem extends Item {

    public FactoryCommandItem() {
        setUnlocalizedName("factoryautomation.command");
        setTextureName(FactoryAutomation.MOD_ID + ":command");
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.tabTools);
    }

    @Override
    public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        // Returning true on the client would prevent vanilla from sending the right-click packet.
        if (world.isRemote) return false;
        UpgradeService service = FactoryAutomation.instance.getUpgrades();
        if (service != null && player instanceof EntityPlayerMP) {
            ToolSettings settings = ToolSettings.read(stack);
            EntityPlayerMP serverPlayer = (EntityPlayerMP) player;
            BlockPos target = new BlockPos(x, y, z);
            if (settings.penetration() > 0) {
                MovingObjectPosition surface = PenetratingTarget.surface(serverPlayer);
                MovingObjectPosition hit = service.target(serverPlayer);
                if (surface == null || surface.blockX != x
                    || surface.blockY != y
                    || surface.blockZ != z
                    || hit == null) {
                    player.addChatMessage(new ChatComponentTranslation("factoryautomation.target.no_block"));
                    return true;
                }
                target = new BlockPos(hit.blockX, hit.blockY, hit.blockZ);
            }
            if (settings.confirm()) {
                player.openGui(FactoryAutomation.instance, 0, world, target.x, target.y, target.z);
            } else {
                UpgradePreview plan = service.preview(serverPlayer, target, settings.connected(), settings.direction());
                UpgradeFailure result = plan.failure == UpgradeFailure.READY ? service.confirm(serverPlayer, plan)
                    : plan.failure;
                player.addChatMessage(
                    result == UpgradeFailure.SUCCESS
                        ? new ChatComponentTranslation(plan.completedKey(), plan.positions.size())
                        : new ChatComponentTranslation(result.translationKey()));
            }
        }
        return true;
    }

    @Override
    public boolean onItemUse(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        // Consume the client block click after its packet was sent, preventing an extra air-use packet.
        return true;
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (!world.isRemote) player.openGui(FactoryAutomation.instance, 1, world, 0, 0, 0);
        return stack;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean advanced) {
        lines.add(StatCollector.translateToLocal("factoryautomation.item.tooltip"));
        lines.add(StatCollector.translateToLocal("factoryautomation.item.materials"));
        ToolSettings settings = ToolSettings.read(stack);
        lines.add(StatCollector.translateToLocal("factoryautomation.item.settings"));
        lines.add(
            StatCollector.translateToLocalFormatted(
                "factoryautomation.settings.mode",
                StatCollector.translateToLocal(
                    settings.direction()
                        .translationKey())));
        lines.add(StatCollector.translateToLocalFormatted("factoryautomation.settings.radius", settings.chainRadius()));
        lines.add(
            StatCollector.translateToLocalFormatted("factoryautomation.settings.penetration", settings.penetration()));
    }
}
