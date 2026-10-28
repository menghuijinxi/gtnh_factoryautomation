package dev.gtnh.factoryautomation.proxy;

import dev.gtnh.factoryautomation.network.PreviewResponse;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

public class CommonProxy {

    public Object createMonitorScreen() {
        return null;
    }

    public Object createStorageDiagnosticScreen(BlockPos origin) {
        return null;
    }

    public void receiveStorageDiagnostic(net.minecraft.nbt.NBTTagCompound tag) {}

    public Object createWebInterfaceScreen(net.minecraft.tileentity.TileEntity tile) {
        return null;
    }

    public void receiveWebAccount(dev.gtnh.factoryautomation.network.WebAccountNetwork.Packet packet) {}

    public void receiveWebPresentation(dev.gtnh.factoryautomation.network.WebPresentationNetwork.Packet packet) {}

    public void receiveBlueprint(net.minecraft.nbt.NBTTagCompound tag) {}

    public Object createBlueprintScreen(boolean settings, BlockPos origin) {
        return null;
    }

    public Object createBlueprintCraftingScreen(net.minecraft.entity.player.EntityPlayer player) {
        return null;
    }

    public void receiveToolBag(dev.gtnh.factoryautomation.network.ToolBagSnapshot snapshot) {}

    public String toolBagKey() {
        return "R";
    }

    public Object createToolBagScreen(net.minecraft.entity.player.EntityPlayer player, int slot) {
        return null;
    }

    public void receiveWireless(dev.gtnh.factoryautomation.network.WirelessSnapshot response) {}

    public Object createWirelessScreen() {
        return null;
    }

    public void init() {}

    public void receivePreview(PreviewResponse response) {}

    public Object createSettingsScreen() {
        return null;
    }

    public Object createCategoryCardScreen() {
        return null;
    }

    public Object createUpgradeScreen(BlockPos origin) {
        return null;
    }
}
