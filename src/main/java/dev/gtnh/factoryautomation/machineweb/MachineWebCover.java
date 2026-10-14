package dev.gtnh.factoryautomation.machineweb;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraftforge.fluids.Fluid;

import cpw.mods.fml.common.Loader;
import dev.gtnh.factoryautomation.FactoryAutomation;
import gregtech.api.covers.CoverContext;
import gregtech.api.interfaces.tileentity.ICoverable;
import gregtech.common.covers.Cover;

/** The physical attachment is client safe; all web access and machine reads belong to the server platform. */
public final class MachineWebCover extends Cover {

    private UUID id = UUID.randomUUID(), owner;
    private String team = "", label = "";
    private boolean enabled = true;
    private boolean located;
    private int dimension, x, y, z;
    private static boolean reportedFailure;
    private static java.lang.reflect.Method platformBridge;

    public MachineWebCover(CoverContext context) {
        super(context, null);
    }

    private static Object bridge(String operation, Object argument) {
        if (!Loader.isModLoaded("singleporthttpprobe")) return null;
        try {
            if (platformBridge == null)
                platformBridge = Class.forName("dev.gtnh.portprobe.machines.GregTechWebMachines")
                    .getMethod("bridge", String.class, Object.class);
            return platformBridge.invoke(null, operation, argument);
        } catch (ReflectiveOperationException | LinkageError error) {
            if (!reportedFailure) {
                FactoryAutomation.LOG.warn("Machine web platform is unavailable; update the server web mod", error);
                reportedFailure = true;
            }
            return null;
        }
    }

    @Override
    public void onPlayerAttach(EntityPlayer player, ItemStack stack) {
        if (player.worldObj.isRemote) return;
        id = UUID.randomUUID();
        located = false;
        owner = player.getUniqueID();
        Object current = bridge("team", owner);
        team = current instanceof String ? (String) current : "";
        label = stack.hasDisplayName() ? stack.getDisplayName() : "";
        changed();
        player.addChatMessage(new ChatComponentTranslation("factoryautomation.machine_web.attached"));
    }

    private void changed() {
        if (getTile() instanceof TileEntity) ((TileEntity) getTile()).markDirty();
        doCoverThings((byte) 0, 0);
    }

    @Override
    public void doCoverThings(byte redstone, long timer) {
        ICoverable tile = getTile();
        if (tile == null || !tile.isServerSide() || owner == null) return;
        String previousId = id.toString();
        rememberLocation(tile);
        if (!previousId.equals(id.toString())) bridge("detach", new Object[] { previousId, this });
        Object current = bridge(
            "attach",
            new Object[] { id.toString(), owner, team, tile, getSide(), this, enabled, label });
        if (current instanceof String && !id.toString()
            .equals(current)) {
            id = UUID.fromString((String) current);
            if (tile instanceof TileEntity) ((TileEntity) tile).markDirty();
        }
    }

    // A copied blueprint must create a distinct web device, even when the original chunk is unloaded.
    private void rememberLocation(ICoverable tile) {
        int currentDimension = tile.getWorld().provider.dimensionId;
        if (located && (dimension != currentDimension || x != tile.getXCoord()
            || y != tile.getYCoord()
            || z != tile.getZCoord())) id = UUID.randomUUID();
        if (!located || dimension != currentDimension
            || x != tile.getXCoord()
            || y != tile.getYCoord()
            || z != tile.getZCoord()) {
            dimension = currentDimension;
            x = tile.getXCoord();
            y = tile.getYCoord();
            z = tile.getZCoord();
            located = true;
            if (tile instanceof TileEntity) ((TileEntity) tile).markDirty();
        }
    }

    @Override
    public void onCoverScrewdriverClick(EntityPlayer player, float x, float y, float z) {
        if (player.worldObj.isRemote || !player.getUniqueID()
            .equals(owner)) return;
        enabled = !enabled;
        changed();
        player.addChatMessage(
            new ChatComponentTranslation(
                enabled ? "factoryautomation.machine_web.enabled" : "factoryautomation.machine_web.disabled"));
    }

    private void detach() {
        ICoverable tile = getTile();
        if (tile != null && tile.isServerSide()) bridge("detach", new Object[] { id.toString(), this });
    }

    @Override
    public void onCoverRemoval() {
        detach();
    }

    @Override
    public void onCoverUnload() {
        detach();
    }

    @Override
    protected void readDataFromNbt(NBTBase value) {
        if (!(value instanceof NBTTagCompound)) return;
        NBTTagCompound data = (NBTTagCompound) value;
        id = uuid(data.getString("webId"), UUID.randomUUID());
        owner = uuid(data.getString("owner"), null);
        team = data.getString("team");
        label = data.getString("label");
        enabled = !data.hasKey("enabled") || data.getBoolean("enabled");
        located = data.hasKey("dimension");
        dimension = data.getInteger("dimension");
        x = data.getInteger("x");
        y = data.getInteger("y");
        z = data.getInteger("z");
    }

    @Override
    protected NBTBase saveDataToNbt() {
        NBTTagCompound data = new NBTTagCompound();
        data.setString("webId", id.toString());
        if (owner != null) data.setString("owner", owner.toString());
        data.setString("team", team);
        data.setString("label", label);
        data.setBoolean("enabled", enabled);
        if (located) {
            data.setInteger("dimension", dimension);
            data.setInteger("x", x);
            data.setInteger("y", y);
            data.setInteger("z", z);
        }
        return data;
    }

    private static UUID uuid(String value, UUID fallback) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            return fallback;
        }
    }

    @Override
    public int getMinimumTickRate() {
        return 20;
    }

    @Override
    public boolean allowsTickRateAddition() {
        return false;
    }

    @Override
    public boolean allowsCopyPasteTool() {
        return false;
    }

    @Override
    public boolean letsEnergyIn() {
        return true;
    }

    @Override
    public boolean letsEnergyOut() {
        return true;
    }

    @Override
    public boolean letsFluidIn(Fluid fluid) {
        return true;
    }

    @Override
    public boolean letsFluidOut(Fluid fluid) {
        return true;
    }

    @Override
    public boolean letsItemsIn(int slot) {
        return true;
    }

    @Override
    public boolean letsItemsOut(int slot) {
        return true;
    }

    @Override
    public boolean letsRedstoneGoIn() {
        return true;
    }

    @Override
    public boolean letsRedstoneGoOut() {
        return true;
    }
}
