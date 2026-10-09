package dev.gtnh.factoryautomation.ae.wireless;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.security.ISecurityGrid;
import appeng.me.GridAccessException;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

public final class WirelessRuntime {

    private static final Map<UUID, TileNetworkAccessPoint> accessPoints = new HashMap<>();
    private static final Set<WirelessBinding> hatches = new HashSet<>();
    private int ticks;

    public static boolean loaded(TileEntity tile) {
        if (tile == null || tile.isInvalid()) return false;
        World world = tile.getWorldObj();
        return world != null && !world.isRemote
            && DimensionManager.getWorld(world.provider.dimensionId) == world
            && world.blockExists(tile.xCoord, tile.yCoord, tile.zCoord)
            && world.getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) == tile;
    }

    public static TileNetworkAccessPoint access(UUID id) {
        TileNetworkAccessPoint access = accessPoints.get(id);
        if (!loaded(access)) {
            accessPoints.remove(id);
            return null;
        }
        return access;
    }

    public static boolean register(TileNetworkAccessPoint tile) {
        if (tile.network() == null) return false;
        TileNetworkAccessPoint current = access(tile.network());
        if (current != null && current != tile) return false;
        accessPoints.put(tile.network(), tile);
        return true;
    }

    public static void remove(TileNetworkAccessPoint tile) {
        if (accessPoints.get(tile.network()) == tile) accessPoints.remove(tile.network());
    }

    public static void register(WirelessBinding binding) {
        hatches.add(binding);
    }

    public static void clear() {
        for (WirelessBinding binding : hatches) binding.disconnect();
        hatches.clear();
        accessPoints.clear();
    }

    public static boolean permitted(TileNetworkAccessPoint access, int playerId) {
        try {
            return access.getProxy()
                .getSecurity()
                .hasPermission(playerId, SecurityPermissions.BUILD);
        } catch (GridAccessException ignored) {
            return false;
        }
    }

    public static boolean visible(NetworkDirectory.Entry entry, EntityPlayer player) {
        TileNetworkAccessPoint access = access(entry.id);
        if (access == null) return entry.owner.equals(player.getUniqueID());
        try {
            ISecurityGrid security = access.getProxy()
                .getSecurity();
            return security.hasPermission(player, SecurityPermissions.BUILD)
                && (entry.owner.equals(player.getUniqueID()) || security.isAvailable());
        } catch (GridAccessException ignored) {
            return false;
        }
    }

    public static List<NetworkDirectory.Entry> visibleEntries(EntityPlayer player, String search) {
        List<NetworkDirectory.Entry> entries = new ArrayList<>();
        for (NetworkDirectory.Entry entry : WirelessNetworkData.get()
            .directory()
            .entries()) {
            if (visible(entry, player)) entries.add(entry);
        }
        return NetworkDirectory.search(entries, search);
    }

    public static WirelessBinding binding(TileEntity tile) {
        if (!(tile instanceof IGregTechTileEntity)) return null;
        Object meta = ((IGregTechTileEntity) tile).getMetaTileEntity();
        return meta instanceof WirelessHatch ? ((WirelessHatch) meta).wirelessBinding() : null;
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++ticks % 20 != 0) return;
        Iterator<WirelessBinding> iterator = hatches.iterator();
        while (iterator.hasNext()) {
            WirelessBinding binding = iterator.next();
            IGregTechTileEntity base = binding.hatch()
                .getBaseMetaTileEntity();
            if (!(base instanceof TileEntity) || !loaded((TileEntity) base)
                || base.getMetaTileEntity() != binding.hatch()) {
                binding.disconnect();
                iterator.remove();
            } else binding.tick();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void interact(PlayerInteractEvent event) {
        if (event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK || event.world.isRemote
            || event.entityPlayer == null
            || !event.world.blockExists(event.x, event.y, event.z)) return;
        TileEntity tile = event.world.getTileEntity(event.x, event.y, event.z);
        WirelessBinding binding = binding(tile);
        if (!(tile instanceof TileNetworkAccessPoint) && binding == null) return;
        EntityPlayer player = event.entityPlayer;
        if (WirelessMemoryCards.isCard(player.getHeldItem())) {
            event.setCanceled(true);
            WirelessMemoryCards.interact(player, tile, binding);
        }
    }
}
