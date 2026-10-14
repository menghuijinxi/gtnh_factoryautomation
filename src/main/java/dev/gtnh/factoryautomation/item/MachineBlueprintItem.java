package dev.gtnh.factoryautomation.item;

import java.util.List;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.blueprint.BlueprintCapture;
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import dev.gtnh.factoryautomation.blueprint.BlueprintOperation;
import dev.gtnh.factoryautomation.blueprint.BlueprintRemoval;
import dev.gtnh.factoryautomation.blueprint.BlueprintSummary;
import dev.gtnh.factoryautomation.blueprint.BlueprintTool;
import dev.gtnh.factoryautomation.gui.ContainerBlueprint;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

public final class MachineBlueprintItem extends Item implements appeng.api.implementations.ICraftingPatternItem {

    @Override
    public appeng.api.networking.crafting.ICraftingPatternDetails getPatternForItem(ItemStack stack, World world) {
        return dev.gtnh.factoryautomation.blueprint.BlueprintBatchPattern.read(stack);
    }

    public MachineBlueprintItem() {
        setUnlocalizedName("factoryautomation.blueprint");
        setTextureName(FactoryAutomation.MOD_ID + ":blueprint");
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.tabTools);
    }

    @Override
    public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        if (world.isRemote) return false;
        if (!(player instanceof EntityPlayerMP server)) return true;
        try {
            if (player.isSneaking()) sneak(stack, player);
            else if (BlueprintTool.canProject(stack) && BlueprintTool.read(stack) != null) {
                BlockPos anchor = BlueprintTool.anchor(player, stack);
                player.openGui(FactoryAutomation.instance, 6, world, anchor.x, anchor.y, anchor.z);
                if (player.openContainer instanceof ContainerBlueprint confirmation)
                    confirmation.offerBlueprintUpdate(new BlockPos(x, y, z));
            } else {
                BlockPos hit = new BlockPos(x, y, z);
                BlockPos start = BlueprintTool.start(stack, world.provider.dimensionId);
                if (BlueprintTool.regionMode(stack) && start == null) {
                    BlueprintTool.start(stack, hit, world.provider.dimensionId);
                    player.addChatMessage(new ChatComponentTranslation("factoryautomation.blueprint.start", x, y, z));
                } else {
                    BlueprintData data = BlueprintTool.regionMode(stack) ? BlueprintCapture.region(server, start, hit)
                        : BlueprintCapture.machine(server, hit);
                    if (BlueprintTool.operation(stack) == BlueprintOperation.COPY) {
                        BlueprintTool.save(stack, data, player, BlueprintTool.regionMode(stack) ? start : hit);
                        player.addChatMessage(
                            new ChatComponentTranslation("factoryautomation.blueprint.saved", data.cells.size()));
                    } else BlueprintRemoval.open(
                        server,
                        data,
                        BlueprintTool.regionMode(stack) ? start : hit,
                        BlueprintTool.operation(stack));
                }
            }
        } catch (RuntimeException exception) {
            for (net.minecraft.util.IChatComponent line : BlueprintSummary.chatMessages(exception))
                player.addChatMessage(line);
            FactoryAutomation.LOG
                .warn("Blueprint capture/use rejected: {}", BlueprintSummary.error(-1, exception), exception);
        }
        player.inventory.markDirty();
        player.inventoryContainer.detectAndSendChanges();
        return true;
    }

    @Override
    public boolean onItemUse(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        return true;
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (!world.isRemote) {
            if (player.isSneaking()) sneak(stack, player);
            else if (player instanceof EntityPlayerMP server && BlueprintTool.regionMode(stack)
                && BlueprintTool.start(stack, player.dimension) != null) {
                    BlockPos hit = BlueprintTool.regionPoint(player);
                    onItemUseFirst(stack, server, world, hit.x, hit.y, hit.z, 1, 0, 0, 0);
                } else player.openGui(FactoryAutomation.instance, 5, world, 0, 0, 0);
            player.inventory.markDirty();
            player.inventoryContainer.detectAndSendChanges();
        }
        return stack;
    }

    private static void sneak(ItemStack stack, EntityPlayer player) {
        BlueprintTool.clear(stack);
        player.addChatMessage(new ChatComponentTranslation("factoryautomation.blueprint.cleared"));
    }

    @Override
    public void onUpdate(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        if (!world.isRemote && selected
            && entity instanceof EntityPlayerMP player
            && player.openContainer == player.inventoryContainer
            && BlueprintTool.initializeTranslation(player, stack)) {
            player.inventory.markDirty();
            player.inventoryContainer.detectAndSendChanges();
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean advanced) {
        lines.add(StatCollector.translateToLocal("factoryautomation.blueprint.tooltip"));
        lines.add(StatCollector.translateToLocal("factoryautomation.blueprint.keys"));
        lines.add(StatCollector.translateToLocal("factoryautomation.blueprint.clear_hint"));
        lines.add(
            StatCollector.translateToLocal(
                "factoryautomation.blueprint.operation_" + BlueprintTool.operation(stack)
                    .key()));
        lines.add(
            StatCollector.translateToLocal(
                BlueprintTool.regionMode(stack) ? "factoryautomation.blueprint.mode_region"
                    : "factoryautomation.blueprint.mode_machine"));
        if (BlueprintTool.tag(stack)
            .hasKey("data")) {
            lines.add(
                StatCollector.translateToLocal(
                    BlueprintTool.tag(stack)
                        .getString("name")));
            lines.add(
                StatCollector.translateToLocalFormatted(
                    "factoryautomation.blueprint.saved",
                    BlueprintTool.tag(stack)
                        .getInteger("count")));
        }
    }
}
