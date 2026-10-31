package dev.gtnh.factoryautomation.toolbag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.network.ToolBagNetwork;

/** The persisted player tag owns the bag while its real selected item occupies a normal inventory slot. */
public final class ToolBagRuntime {

    private static final String SAVED_SESSION = "factoryautomation:activeToolBag";
    private static final Map<EntityPlayer, ToolBagSession> sessions = Collections.synchronizedMap(new WeakHashMap<>());

    public static ToolBagSession session(EntityPlayer player) {
        ToolBagSession session = sessions.get(player);
        if (session == null && persisted(player).hasKey(SAVED_SESSION, 10)) {
            session = ToolBagSession.read(persisted(player).getCompoundTag(SAVED_SESSION));
            if (session != null) sessions.put(player, session);
        }
        return session;
    }

    private static NBTTagCompound persisted(EntityPlayer player) {
        NBTTagCompound root = player.getEntityData();
        if (!root.hasKey(EntityPlayer.PERSISTED_NBT_TAG, 10))
            root.setTag(EntityPlayer.PERSISTED_NBT_TAG, new NBTTagCompound());
        return root.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
    }

    private static void save(EntityPlayer player, ToolBagSession session) {
        sessions.put(player, session);
        persisted(player).setTag(SAVED_SESSION, session.write());
    }

    public static void applySnapshot(EntityPlayer player, ToolBagSession session) {
        if (session == null) forget(player);
        else save(player, session);
    }

    /** Stored items remain carried while a selected item temporarily occupies the bag's inventory slot. */
    public static List<ItemStack> carriedBags(EntityPlayer player) {
        List<ItemStack> bags = new ArrayList<>();
        if (player == null) return bags;
        ToolBagSession active = session(player);
        boolean containsActive = false;
        for (ItemStack stack : player.inventory.mainInventory) {
            if (!ToolBagContents.isBag(stack) || stack.stackSize <= 0) continue;
            bags.add(stack);
            containsActive |= active != null && ToolBagContents.identity(stack)
                .equals(ToolBagContents.identity(active.bag));
        }
        if (active != null && !containsActive) bags.add(active.bag);
        return bags;
    }

    /** Persist extraction from the hidden active bag as well as ordinary bag stacks, then synchronize once. */
    public static void storageChanged(EntityPlayer player) {
        ToolBagSession active = session(player);
        if (active != null) save(player, active);
        synchronize(player);
    }

    /** External tools can transfer a tagged copy into a machine without calling Container.slotClick. */
    public static void prepareStorage(EntityPlayer player) {
        if (player.worldObj.isRemote) return;
        ToolBagSession active = session(player);
        boolean changed = false;
        for (ItemStack stack : player.inventory.mainInventory) changed |= clearInactiveMarker(active, stack);
        changed |= clearInactiveMarker(active, player.inventory.getItemStack());
        if (changed) player.inventory.markDirty();
    }

    private static boolean clearInactiveMarker(ToolBagSession active, ItemStack stack) {
        return ToolBagSession.isEquipped(stack) && (active == null || !active.owns(stack))
            && ToolBagSession.clearMarker(stack);
    }

    private static void forget(EntityPlayer player) {
        sessions.remove(player);
        persisted(player).removeTag(SAVED_SESSION);
    }

    public static boolean hasHeldBag(EntityPlayer player) {
        if (player == null) return false;
        if (ToolBagContents.isBag(player.getHeldItem())) return true;
        ToolBagSession session = session(player);
        return session != null && session.playerSlot == player.inventory.currentItem
            && session.owns(player.getHeldItem());
    }

    public static boolean select(EntityPlayerMP player, int slot) {
        if (slot == ToolBagWheel.CENTER) {
            restore(player);
            return true;
        }
        if (!ToolBagContents.validSlot(slot)) return false;
        ToolBagSession session = session(player);
        ItemStack held = player.getHeldItem();
        if (session == null) {
            if (!ToolBagContents.isBag(held)) return false;
            session = new ToolBagSession(held, player.inventory.currentItem);
        } else if (session.playerSlot != player.inventory.currentItem || !session.owns(held)) return false;
        ItemStack selected = session.select(slot, session.selectedSlot < 0 ? null : held);
        if (selected == null) return false;
        player.inventory.setInventorySlotContents(session.playerSlot, selected);
        save(player, session);
        synchronize(player);
        return true;
    }

    public static void restore(EntityPlayer player) {
        ToolBagSession session = session(player);
        if (session == null) return;
        ItemStack current = player.inventory.getStackInSlot(session.playerSlot);
        if (ToolBagContents.isBag(current) && ToolBagContents.identity(current)
            .equals(ToolBagContents.identity(session.bag))) {
            forget(player);
            synchronize(player);
            return;
        }
        // If an external inventory move happened, recover from the live tagged stack rather than duplicating it.
        boolean found = session.owns(current);
        if (!found) {
            for (int i = 0; i < player.inventory.mainInventory.length; i++) {
                if (!session.owns(player.inventory.mainInventory[i])) continue;
                session.playerSlot = i;
                current = player.inventory.mainInventory[i];
                found = true;
                break;
            }
        }
        if (!found && session.owns(player.inventory.getItemStack())) {
            current = player.inventory.getItemStack();
            player.inventory.setItemStack(null);
            found = true;
        }
        if (!found && player.openContainer != null) {
            for (Object entry : player.openContainer.inventorySlots) {
                Slot slot = (Slot) entry;
                if (!session.owns(slot.getStack())) continue;
                current = slot.getStack();
                slot.putStack(null);
                found = true;
                break;
            }
        }
        ItemStack destination = player.inventory.getStackInSlot(session.playerSlot);
        ItemStack displaced = current != destination || ToolBagContents.isBag(current) ? destination : null;
        if (ToolBagContents.isBag(current)) current = null;
        player.inventory.setInventorySlotContents(session.playerSlot, session.finish(current));
        forget(player);
        // The bag must occupy its slot before re-inserting an unrelated stack, or insertion can select that same slot.
        if (displaced != null && !player.inventory.addItemStackToInventory(displaced))
            player.dropPlayerItemWithRandomChoice(displaced, false);
        synchronize(player);
    }

    public static void reconcile(EntityPlayerMP player) {
        ToolBagSession session = session(player);
        if (session == null) return;
        ItemStack current = player.inventory.getStackInSlot(session.playerSlot);
        // Empty food / blocks / broken tools, or container items returned by normal use, all restore the bag.
        if (!session.owns(current) || current.stackSize <= 0) restore(player);
    }

    private static void synchronize(EntityPlayer player) {
        player.inventory.markDirty();
        if (player instanceof EntityPlayerMP server) {
            server.inventoryContainer.detectAndSendChanges();
            if (server.openContainer != server.inventoryContainer) server.openContainer.detectAndSendChanges();
            ToolBagNetwork.sync(server);
        }
    }

    /** Repack before a click can split, transfer, drop, hotbar-swap or creatively copy the selected stack. */
    public static void beforeSlotClick(Container container, int slotId, int button, int mode, EntityPlayer player) {
        ToolBagSession session = session(player);
        if (session == null) return;
        boolean affected = mode == 6 || mode == 2 && button == session.playerSlot;
        if (slotId >= 0 && slotId < container.inventorySlots.size()) {
            Slot slot = (Slot) container.inventorySlots.get(slotId);
            affected |= slot.inventory == player.inventory && slot.getSlotIndex() == session.playerSlot;
        }
        if (affected) restore(player);
    }

    @SubscribeEvent
    public void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof EntityPlayerMP player) reconcile(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void toss(ItemTossEvent event) {
        if (!(event.player instanceof EntityPlayerMP player)) return;
        ToolBagSession session = session(player);
        ItemStack dropped = event.entityItem.getEntityItem();
        if (session == null || !session.owns(dropped)) return;
        ItemStack remainder = player.inventory.getStackInSlot(session.playerSlot);
        ItemStack bag = session.finishDropped(dropped, remainder);
        if (session.owns(remainder)) player.inventory.setInventorySlotContents(session.playerSlot, null);
        event.entityItem.setEntityItemStack(bag);
        forget(player);
        synchronize(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void death(LivingDeathEvent event) {
        if (event.entityLiving instanceof EntityPlayerMP player) restore(player);
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.player instanceof EntityPlayerMP) restore(event.player);
        else sessions.remove(event.player);
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        resynchronize(event.player);
    }

    @SubscribeEvent
    public void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        resynchronize(event.player);
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        resynchronize(event.player);
    }

    private static void resynchronize(EntityPlayer entity) {
        if (entity instanceof EntityPlayerMP player) {
            // Respawn packets replace the client player, including its locally cached hidden bag session.
            ToolBagNetwork.invalidate(player);
            reconcile(player);
            ToolBagNetwork.sync(player);
        }
    }

    public static void clear() {
        sessions.clear();
    }
}
