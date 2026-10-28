package dev.gtnh.factoryautomation.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;

import cpw.mods.fml.common.network.IGuiHandler;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

public final class UpgradeGuiHandler implements IGuiHandler {

    @Override
    public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (!(player instanceof EntityPlayerMP)) return null;
        if (id == dev.gtnh.factoryautomation.monitor.MonitorBlock.GUI && world.blockExists(x, y, z)
            && world.getTileEntity(x, y, z) instanceof dev.gtnh.factoryautomation.monitor.TileMonitor tile
            && tile.canUse(player))
            return new dev.gtnh.factoryautomation.monitor.MonitorContainer((EntityPlayerMP) player, tile);
        if (id == dev.gtnh.factoryautomation.monitor.MonitorItem.GUI && player.getHeldItem() != null
            && player.getHeldItem()
                .getItem() == FactoryAutomation.machineMonitor)
            return new dev.gtnh.factoryautomation.monitor.MonitorContainer((EntityPlayerMP) player);
        if (id == dev.gtnh.factoryautomation.item.StorageDiagnosticItem.GUI && player.getHeldItem() != null
            && player.getHeldItem()
                .getItem() == FactoryAutomation.storageDiagnostic
            && world.blockExists(x, y, z)
            && player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= 64)
            return new ContainerStorageDiagnostic((EntityPlayerMP) player, new BlockPos(x, y, z));
        if (id == dev.gtnh.factoryautomation.blueprint.BlueprintCrafting.CONFIRM_GUI)
            return dev.gtnh.factoryautomation.blueprint.BlueprintCrafting.createConfirmation((EntityPlayerMP) player);
        if (id == 7 && world.getTileEntity(x, y, z) instanceof dev.gtnh.factoryautomation.ae.web.TileWebInterface tile
            && dev.gtnh.factoryautomation.ae.web.WebContent.configure(tile, player))
            return new dev.gtnh.factoryautomation.ae.web.ContainerWebInterface(tile);
        if ((id == 5 || id == 6) && dev.gtnh.factoryautomation.blueprint.BlueprintTool.isTool(player.getHeldItem()))
            return id == 5 ? new ContainerBlueprint(true, (EntityPlayerMP) player, new BlockPos(x, y, z))
                : dev.gtnh.factoryautomation.blueprint.BlueprintRemoval
                    .container((EntityPlayerMP) player, new BlockPos(x, y, z));
        if (id == 4 && x >= 0
            && x < 9
            && dev.gtnh.factoryautomation.toolbag.ToolBagContents.isBag(player.inventory.getStackInSlot(x)))
            return new ContainerToolBag(player, x);
        if (id == 3 && world.blockExists(x, y, z)) {
            net.minecraft.tileentity.TileEntity tile = world.getTileEntity(x, y, z);
            return ContainerWireless.mayConfigure(player, tile) ? new ContainerWireless((EntityPlayerMP) player, tile)
                : null;
        }
        if (id == 1) return new ContainerSettings((EntityPlayerMP) player);
        if (id == 2 && dev.gtnh.factoryautomation.ae.CategoryCards.isCard(player.getHeldItem()))
            return new ContainerCategoryCard((EntityPlayerMP) player);
        if (id != 0 || FactoryAutomation.instance.getUpgrades() == null) return null;
        return new ContainerUpgrade(
            (EntityPlayerMP) player,
            FactoryAutomation.instance.getUpgrades(),
            new BlockPos(x, y, z));
    }

    @Override
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == dev.gtnh.factoryautomation.monitor.MonitorItem.GUI
            || id == dev.gtnh.factoryautomation.monitor.MonitorBlock.GUI)
            return FactoryAutomation.proxy.createMonitorScreen();
        if (id == dev.gtnh.factoryautomation.item.StorageDiagnosticItem.GUI)
            return FactoryAutomation.proxy.createStorageDiagnosticScreen(new BlockPos(x, y, z));
        if (id == dev.gtnh.factoryautomation.blueprint.BlueprintCrafting.CONFIRM_GUI)
            return FactoryAutomation.proxy.createBlueprintCraftingScreen(player);
        if (id == 7) return FactoryAutomation.proxy.createWebInterfaceScreen(world.getTileEntity(x, y, z));
        if (id == 5 || id == 6) return FactoryAutomation.proxy.createBlueprintScreen(id == 5, new BlockPos(x, y, z));
        if (id == 4) return FactoryAutomation.proxy.createToolBagScreen(player, x);
        if (id == 3) return FactoryAutomation.proxy.createWirelessScreen();
        if (id == 1) return FactoryAutomation.proxy.createSettingsScreen();
        if (id == 2) return FactoryAutomation.proxy.createCategoryCardScreen();
        return id == 0 ? FactoryAutomation.proxy.createUpgradeScreen(new BlockPos(x, y, z)) : null;
    }
}
