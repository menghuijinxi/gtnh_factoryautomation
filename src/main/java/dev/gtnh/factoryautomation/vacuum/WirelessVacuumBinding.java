package dev.gtnh.factoryautomation.vacuum;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;

public final class WirelessVacuumBinding {

    public static final String TAG = "factoryVacuumWireless";
    private final WirelessVacuumEndpoint endpoint;
    private UUID network;
    private UUID world;

    public WirelessVacuumBinding(WirelessVacuumEndpoint endpoint) {
        this.endpoint = endpoint;
    }

    public static WirelessVacuumBinding of(TileEntity tile) {
        return tile instanceof IGregTechTileEntity base
            && base.getMetaTileEntity() instanceof WirelessVacuumEndpoint endpoint ? endpoint.vacuumBinding() : null;
    }

    public TileEntity tile() {
        return (TileEntity) endpoint.getBaseMetaTileEntity();
    }

    public UUID network() {
        return network;
    }

    public UUID world() {
        return world;
    }

    public int color() {
        return endpoint.getBaseMetaTileEntity()
            .getColorization();
    }

    public void registerColor() {
        UUID id = channel();
        if (id != null) VacuumNetworkData.get()
            .registerColor(id, color());
    }

    public static boolean mayConfigure(TileEntity tile, EntityPlayer player) {
        return player != null && WirelessRuntime.loaded(tile)
            && player.worldObj == tile.getWorldObj()
            && of(tile) != null
            && (!((BaseMetaTileEntity) tile).privateAccess() || player.getUniqueID()
                .equals(((IGregTechTileEntity) tile).getOwnerUuid()))
            && ((IGregTechTileEntity) tile).getMetaTileEntity()
                .isAccessAllowed(player);
    }

    public UUID channel() {
        if (network == null) return null;
        VacuumNetworkData data = VacuumNetworkData.get();
        return data.worldId()
            .equals(world)
                ? data.directory()
                    .resolve(network)
                : null;
    }

    public boolean bind(UUID id, EntityPlayer player) {
        if (!mayConfigure(tile(), player)) return false;
        VacuumNetworkData data = VacuumNetworkData.get();
        UUID resolved = data.directory()
            .resolve(id);
        if (id != null && resolved == null) return false;
        network = resolved;
        world = network == null ? null : data.worldId();
        if (network != null) data.registerColor(network, color());
        tile().markDirty();
        WirelessVacuumLinks.update(endpoint);
        return true;
    }

    public String status() {
        if (network == null) return "unbound";
        if (channel() == null) return "missing";
        if (endpoint.getBaseMetaTileEntity()
            .getColorization() < 0) return "unpainted";
        if (endpoint.wirelessController() == null || !endpoint.wirelessController()
            .isValid()) return "no_factory";
        return "online";
    }

    public void save(NBTTagCompound tag) {
        if (network == null || world == null) {
            tag.removeTag(TAG);
            return;
        }
        NBTTagCompound saved = new NBTTagCompound();
        saved.setString("network", network.toString());
        saved.setString("world", world.toString());
        tag.setTag(TAG, saved);
    }

    public void load(NBTTagCompound tag) {
        NBTTagCompound saved = tag.getCompoundTag(TAG);
        network = NetworkDirectory.parseId(saved.getString("network"));
        world = NetworkDirectory.parseId(saved.getString("world"));
        if (network == null || world == null) {
            network = null;
            world = null;
        }
    }
}
