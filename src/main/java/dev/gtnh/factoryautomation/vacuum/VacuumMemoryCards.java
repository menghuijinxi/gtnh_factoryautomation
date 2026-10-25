package dev.gtnh.factoryautomation.vacuum;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.MemoryCardMessages;
import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.ae.wireless.WirelessCardData;
import dev.gtnh.factoryautomation.ae.wireless.WirelessMemoryCards;

/** Native AE cards remain a convenience tool; vacuum and AE settings never bind across namespaces. */
public final class VacuumMemoryCards {

    public static final String SETTINGS = "factoryautomation.vacuum.memory";
    private static final String TOOLTIP = "factoryautomation.vacuum.select_channel";

    private VacuumMemoryCards() {}

    public static UUID readNetwork(ItemStack stack) {
        if (!WirelessMemoryCards.isCard(stack)) return null;
        IMemoryCard card = (IMemoryCard) stack.getItem();
        if (!SETTINGS.equals(card.getSettingsName(stack))) return null;
        NBTTagCompound saved = card.getData(stack);
        VacuumNetworkData data = VacuumNetworkData.get();
        if (saved == null || !data.worldId()
            .equals(NetworkDirectory.parseId(saved.getString("world")))) return null;
        return data.directory()
            .resolve(NetworkDirectory.parseId(saved.getString("network")));
    }

    public static void interact(EntityPlayer player, WirelessVacuumBinding binding) {
        ItemStack stack = player.getHeldItem();
        IMemoryCard card = (IMemoryCard) stack.getItem();
        if (!dev.gtnh.factoryautomation.gui.ContainerWireless.mayConfigure(player, binding.tile())) {
            card.notifyUser(player, MemoryCardMessages.INVALID_MACHINE);
            return;
        }
        if (player.isSneaking()) {
            VacuumNetworkData data = VacuumNetworkData.get();
            NetworkDirectory.Entry entry = data.directory()
                .get(binding.channel());
            if (entry == null) {
                card.notifyUser(player, MemoryCardMessages.INVALID_MACHINE);
                return;
            }
            card.setMemoryCardContents(stack, SETTINGS, WirelessCardData.save(data.worldId(), entry, TOOLTIP));
            player.inventory.markDirty();
            player.inventoryContainer.detectAndSendChanges();
            card.notifyUser(player, MemoryCardMessages.SETTINGS_SAVED);
        } else {
            UUID id = readNetwork(stack);
            card.notifyUser(
                player,
                id != null && binding.bind(id, player) ? MemoryCardMessages.SETTINGS_LOADED
                    : MemoryCardMessages.INVALID_MACHINE);
        }
    }

    public static void refreshInventory(EntityPlayer player) {
        boolean changed = false;
        for (ItemStack stack : player.inventory.mainInventory) {
            if (!WirelessMemoryCards.isCard(stack)) continue;
            IMemoryCard card = (IMemoryCard) stack.getItem();
            if (!SETTINGS.equals(card.getSettingsName(stack))) continue;
            UUID id = readNetwork(stack);
            if (id == null) continue;
            VacuumNetworkData data = VacuumNetworkData.get();
            NBTTagCompound saved = card.getData(stack);
            if (!WirelessCardData.refresh(
                saved,
                data.worldId(),
                data.directory()
                    .get(id),
                TOOLTIP)) continue;
            card.setMemoryCardContents(stack, SETTINGS, saved);
            changed = true;
        }
        if (changed) {
            player.inventory.markDirty();
            player.inventoryContainer.detectAndSendChanges();
        }
    }
}
