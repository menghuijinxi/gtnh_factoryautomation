package dev.gtnh.factoryautomation.ae.web;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.networking.GridFlags;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.util.AECableType;
import appeng.api.util.DimensionalCoord;
import appeng.me.helpers.AENetworkProxy;
import appeng.me.helpers.IGridProxyable;

public final class TileWebInterface extends TileEntity implements IGridProxyable, IActionHost {

    private final AENetworkProxy proxy = new AENetworkProxy(this, "proxy", new ItemStack(WebContent.block), true);
    private boolean ready;
    private int ticks;
    public UUID id = UUID.randomUUID();
    public UUID owner;
    public String team = "";
    public String label = "ME 网页接口";
    public boolean teamOnly = true;
    public boolean enabled = true;

    public TileWebInterface() {
        proxy.setFlags(GridFlags.REQUIRE_CHANNEL);
        proxy.setIdlePowerUsage(1);
    }

    public void placed(EntityPlayer player) {
        id = UUID.randomUUID();
        owner = player.getUniqueID();
        proxy.setOwner(player);
        Object result = WebContent.call("team", this, owner);
        team = result instanceof String ? (String) result : "";
        markDirty();
    }

    @Override
    public void updateEntity() {
        if (worldObj.isRemote || owner == null) return;
        if (!ready) {
            proxy.onReady();
            ready = true;
        }
        if (++ticks % 20 == 0) WebContent.call("attach", this, null);
    }

    public void settings(EntityPlayer player, int action) {
        if (!WebContent.configure(this, player)) return;
        if (action == 0) enabled = !enabled;
        else if (action == 1) {
            teamOnly = !teamOnly;
            if (teamOnly) {
                Object current = WebContent.call("team", this, player.getUniqueID());
                team = current instanceof String ? (String) current : "";
                owner = player.getUniqueID();
            }
        } else return;
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
        WebContent.call("changed", this, null);
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        proxy.readFromNBT(tag);
        id = parse(tag.getString("webId"), UUID.randomUUID());
        owner = parse(tag.getString("webOwner"), null);
        team = tag.getString("webTeam");
        if (tag.hasKey("webLabel", 8)) label = tag.getString("webLabel");
        teamOnly = !tag.hasKey("webTeamOnly") || tag.getBoolean("webTeamOnly");
        enabled = !tag.hasKey("webEnabled") || tag.getBoolean("webEnabled");
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        proxy.writeToNBT(tag);
        tag.setString("webId", id.toString());
        if (owner != null) tag.setString("webOwner", owner.toString());
        tag.setString("webTeam", team);
        tag.setString("webLabel", label);
        tag.setBoolean("webTeamOnly", teamOnly);
        tag.setBoolean("webEnabled", enabled);
    }

    private static UUID parse(String value, UUID fallback) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    @Override
    public void invalidate() {
        if (worldObj != null && !worldObj.isRemote) WebContent.call("detach", this, null);
        proxy.invalidate();
        ready = false;
        super.invalidate();
    }

    @Override
    public void onChunkUnload() {
        if (!worldObj.isRemote) WebContent.call("detach", this, null);
        NBTTagCompound saved = new NBTTagCompound();
        proxy.writeToNBT(saved);
        proxy.onChunkUnload();
        proxy.readFromNBT(saved);
        ready = false;
        super.onChunkUnload();
    }

    @Override
    public AENetworkProxy getProxy() {
        return proxy;
    }

    @Override
    public IGridNode getGridNode(ForgeDirection direction) {
        return proxy.getNode();
    }

    @Override
    public IGridNode getActionableNode() {
        return proxy.getNode();
    }

    @Override
    public AECableType getCableConnectionType(ForgeDirection direction) {
        return AECableType.SMART;
    }

    @Override
    public DimensionalCoord getLocation() {
        return new DimensionalCoord(this);
    }

    @Override
    public void gridChanged() {
        if (worldObj != null && !worldObj.isRemote) WebContent.call("changed", this, null);
    }

    @Override
    public void securityBreak() {
        worldObj.func_147480_a(xCoord, yCoord, zCoord, true);
    }

    @Override
    public Packet getDescriptionPacket() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("webTeamOnly", teamOnly);
        tag.setBoolean("webEnabled", enabled);
        tag.setString("webTeam", team.isEmpty() ? "本人" : "同团队");
        tag.setString("webLabel", label);
        return new S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 0, tag);
    }

    @Override
    public void onDataPacket(NetworkManager manager, S35PacketUpdateTileEntity packet) {
        NBTTagCompound tag = packet.func_148857_g();
        teamOnly = tag.getBoolean("webTeamOnly");
        enabled = tag.getBoolean("webEnabled");
        team = tag.getString("webTeam");
        label = tag.getString("webLabel");
    }
}
