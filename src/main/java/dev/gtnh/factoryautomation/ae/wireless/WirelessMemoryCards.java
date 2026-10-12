package dev.gtnh.factoryautomation.ae.wireless;

import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;

import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.MemoryCardMessages;
import dev.gtnh.factoryautomation.gui.ContainerWireless;

public final class WirelessMemoryCards {

    private static final String SETTINGS = WirelessCardData.SETTINGS;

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
            NBTTagCompound saved = WirelessCardData.save(data.worldId(), entry);
            card.setMemoryCardContents(stack, SETTINGS, saved);
            player.inventory.markDirty();
            player.inventoryContainer.detectAndSendChanges();
            card.notifyUser(player, MemoryCardMessages.SETTINGS_SAVED);
            return;
        }
        UUID id = readNetwork(stack, data, entry -> WirelessRuntime.visible(entry, player));
        if (id == null) {
            card.notifyUser(player, MemoryCardMessages.INVALID_MACHINE);
            return;
        }
        boolean success = true;
        if (binding != null) success = binding.bind(id, player);
        else {
            TileNetworkAccessPoint point = (TileNetworkAccessPoint) tile;
            String error = point.mayJoin(id, player);
            if (!error.isEmpty()) {
                player.addChatMessage(new ChatComponentTranslation("factoryautomation.wireless.error." + error));
                return;
            }
            success = point.restore(id, player);
        }
        card.notifyUser(player, success ? MemoryCardMessages.SETTINGS_LOADED : MemoryCardMessages.INVALID_MACHINE);
    }

    /** Both manual and placement binding use the same world, identity and permission checks. */
    static UUID readNetwork(ItemStack stack, WirelessNetworkData data, Predicate<NetworkDirectory.Entry> visible) {
        if (!isCard(stack)) return null;
        IMemoryCard card = (IMemoryCard) stack.getItem();
        if (!SETTINGS.equals(card.getSettingsName(stack))) return null;
        NBTTagCompound saved = card.getData(stack);
        if (saved == null || !data.worldId()
            .equals(NetworkDirectory.parseId(saved.getString("world")))) return null;
        NetworkDirectory.Entry entry = data.directory()
            .get(
                data.directory()
                    .resolve(NetworkDirectory.parseId(saved.getString("network"))));
        return entry != null && visible.test(entry) ? entry.id : null;
    }

    /** Native item tooltips read only synchronized NBT; refresh descriptions on the server at most once a second. */
    public static void refreshInventory(EntityPlayer player) {
        WirelessNetworkData data = null;
        boolean changed = false;
        for (ItemStack stack : player.inventory.mainInventory) {
            if (!isCard(stack)) continue;
            IMemoryCard card = (IMemoryCard) stack.getItem();
            if (!SETTINGS.equals(card.getSettingsName(stack))) continue;
            if (data == null) data = WirelessNetworkData.get();
            NBTTagCompound saved = card.getData(stack);
            if (saved == null || !data.worldId()
                .equals(NetworkDirectory.parseId(saved.getString("world")))) continue;
            UUID previous = NetworkDirectory.parseId(saved.getString("network"));
            NetworkDirectory.Entry entry = data.directory()
                .get(
                    data.directory()
                        .resolve(previous));
            if (entry == null || !WirelessRuntime.visible(entry, player)) continue;
            if (!entry.id.equals(previous)) saved = WirelessCardData.save(data.worldId(), entry);
            else if (!WirelessCardData.refresh(saved, data.worldId(), entry)) continue;
            card.setMemoryCardContents(stack, SETTINGS, saved);
            changed = true;
        }
        if (changed) {
            player.inventory.markDirty();
            player.inventoryContainer.detectAndSendChanges();
        }
    }
}
