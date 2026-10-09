package dev.gtnh.factoryautomation.ae.wireless;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.MemoryCardMessages;
import dev.gtnh.factoryautomation.gui.ContainerWireless;

public final class WirelessMemoryCards {

    private static final String SETTINGS = "factoryautomation.wireless.memory";

    private WirelessMemoryCards() {}

    public static boolean isCard(ItemStack stack) {
        return stack != null && stack.getItem() instanceof IMemoryCard;
    }

    public static void interact(EntityPlayer player, TileEntity tile, WirelessBinding binding) {
        ItemStack stack = player.getHeldItem();
        IMemoryCard card = (IMemoryCard) stack.getItem();
        if (!ContainerWireless.mayConfigure(player, tile)) {
            card.notifyUser(player, MemoryCardMessages.INVALID_MACHINE);
            return;
        }
        WirelessNetworkData data = WirelessNetworkData.get();
        if (player.isSneaking()) {
            UUID id = binding == null ? ((TileNetworkAccessPoint) tile).network() : binding.network();
            NetworkDirectory.Entry entry = data.directory()
                .get(id);
            if (entry == null || !WirelessRuntime.visible(entry, player)) {
                card.notifyUser(player, MemoryCardMessages.INVALID_MACHINE);
                return;
            }
            NBTTagCompound saved = new NBTTagCompound();
            saved.setString("network", id.toString());
            saved.setString(
                "world",
                data.worldId()
                    .toString());
            card.setMemoryCardContents(stack, SETTINGS, saved);
            player.inventory.markDirty();
            player.inventoryContainer.detectAndSendChanges();
            card.notifyUser(player, MemoryCardMessages.SETTINGS_SAVED);
            return;
        }
        NBTTagCompound saved = card.getData(stack);
        UUID id = NetworkDirectory.parseId(saved.getString("network"));
        NetworkDirectory.Entry entry = data.directory()
            .get(id);
        if (!SETTINGS.equals(card.getSettingsName(stack)) || !data.worldId()
            .equals(NetworkDirectory.parseId(saved.getString("world")))
            || entry == null
            || !WirelessRuntime.visible(entry, player)) {
            card.notifyUser(player, MemoryCardMessages.INVALID_MACHINE);
            return;
        }
        boolean success = true;
        if (binding != null) binding.bind(id, player);
        else success = ((TileNetworkAccessPoint) tile).restore(id, player);
        card.notifyUser(player, success ? MemoryCardMessages.SETTINGS_LOADED : MemoryCardMessages.INVALID_MACHINE);
    }
}
