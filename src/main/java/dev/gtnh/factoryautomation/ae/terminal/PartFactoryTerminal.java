package dev.gtnh.factoryautomation.ae.terminal;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGridNode;
import appeng.api.parts.IPartHost;
import appeng.core.sync.GuiBridge;
import appeng.me.helpers.AENetworkProxy;
import appeng.parts.AEBasePart;
import appeng.parts.reporting.PartCraftingTerminal;
import appeng.parts.reporting.PartInterfaceTerminal;
import appeng.parts.reporting.PartPatternTerminal;
import appeng.parts.reporting.PartPatternTerminalEx;
import appeng.parts.reporting.PartTerminal;

/** One real AE cable-bus face and network node, with independent native inventories for its five pages. */
public final class PartFactoryTerminal extends PartCraftingTerminal {

    private final AEBasePart[] terminals = new AEBasePart[5];
    private final NBTTagCompound[] recipes = new NBTTagCompound[5];

    public PartFactoryTerminal(ItemStack stack) {
        super(stack);
        terminals[0] = this;
    }

    private void createTerminals() {
        if (terminals[1] != null) return;
        terminals[1] = new PartPatternTerminal(getItemStack()) {

            @Override
            public AENetworkProxy getProxy() {
                return PartFactoryTerminal.this.getProxy();
            }

            @Override
            public IGridNode getGridNode(ForgeDirection side) {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }

            @Override
            public IGridNode getGridNode() {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }

            @Override
            public IGridNode getActionableNode() {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }
        };
        terminals[2] = new PartPatternTerminalEx(getItemStack()) {

            @Override
            public AENetworkProxy getProxy() {
                return PartFactoryTerminal.this.getProxy();
            }

            @Override
            public IGridNode getGridNode(ForgeDirection side) {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }

            @Override
            public IGridNode getGridNode() {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }

            @Override
            public IGridNode getActionableNode() {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }
        };
        terminals[3] = new PartInterfaceTerminal(getItemStack()) {

            @Override
            public AENetworkProxy getProxy() {
                return PartFactoryTerminal.this.getProxy();
            }

            @Override
            public IGridNode getGridNode(ForgeDirection side) {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }

            @Override
            public IGridNode getGridNode() {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }

            @Override
            public IGridNode getActionableNode() {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }

            @Override
            public boolean needsUpdate() {
                return getTile() != null && getTile().getWorldObj()
                    .getTotalWorldTime() % 20 == 0;
            }
        };
        terminals[4] = new PartTerminal(getItemStack()) {

            @Override
            public AENetworkProxy getProxy() {
                return PartFactoryTerminal.this.getProxy();
            }

            @Override
            public IGridNode getGridNode(ForgeDirection side) {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }

            @Override
            public IGridNode getGridNode() {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }

            @Override
            public IGridNode getActionableNode() {
                return PartFactoryTerminal.this.getProxy()
                    .getNode();
            }
        };
        if (getHost() != null)
            for (int i = 1; i < terminals.length; i++) terminals[i].setPartHostInfo(getSide(), getHost(), getTile());
    }

    @Override
    public void setPartHostInfo(ForgeDirection side, IPartHost host, TileEntity tile) {
        super.setPartHostInfo(side, host, tile);
        createTerminals();
        for (int i = 1; i < terminals.length; i++) terminals[i].setPartHostInfo(side, host, tile);
    }

    public AEBasePart terminal(TerminalMode mode) {
        createTerminals();
        return terminals[mode.ordinal()];
    }

    public AEBasePart guiHost(GuiBridge gui) {
        for (TerminalMode mode : TerminalMode.values()) if (mode.gui == gui) return terminal(mode);
        return this;
    }

    @Override
    public GuiBridge getGui(EntityPlayer player) {
        GuiBridge gui = TerminalPreferences.lastMode(player).gui;
        TileEntity tile = getTile();
        return gui.hasPermissions(tile, tile.xCoord, tile.yCoord, tile.zCoord, getSide(), player) ? gui
            : super.getGui(player);
    }

    public boolean owns(Object host) {
        createTerminals();
        for (AEBasePart terminal : terminals) if (host == terminal) return true;
        return false;
    }

    public NBTTagCompound recipe(int mode) {
        return recipes[mode] == null ? new NBTTagCompound() : (NBTTagCompound) recipes[mode].copy();
    }

    public void recipe(int mode, NBTTagCompound value) {
        recipes[mode] = (NBTTagCompound) value.copy();
        getHost().markForSave();
    }

    public boolean available(EntityPlayer player) {
        TileEntity tile = getTile();
        if (tile == null || tile.isInvalid()
            || tile.getWorldObj() == null
            || tile.getWorldObj()
                .getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) != tile
            || getHost().getPart(getSide()) != this
            || player.worldObj != tile.getWorldObj()
            || player.getDistanceSq(tile.xCoord + .5, tile.yCoord + .5, tile.zCoord + .5) > 64
            || !getProxy().isActive()) return false;
        try {
            return getProxy().getSecurity()
                .hasPermission(player, SecurityPermissions.CRAFT);
        } catch (appeng.me.GridAccessException offline) {
            return false;
        }
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        createTerminals();
        for (int i = 1; i < terminals.length; i++)
            if (tag.hasKey("terminal" + i)) terminals[i].readFromNBT(tag.getCompoundTag("terminal" + i));
        for (int i = 0; i < recipes.length; i++) recipes[i] = tag.getCompoundTag("recipe" + i);
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        createTerminals();
        for (int i = 1; i < terminals.length; i++) {
            NBTTagCompound data = new NBTTagCompound();
            terminals[i].writeToNBT(data);
            tag.setTag("terminal" + i, data);
        }
        for (int i = 0; i < recipes.length; i++) tag.setTag("recipe" + i, recipe(i));
    }

    @Override
    public void getDrops(List<ItemStack> drops, boolean wrenched) {
        super.getDrops(drops, wrenched);
        createTerminals();
        for (int i = 1; i < terminals.length; i++) terminals[i].getDrops(drops, wrenched);
    }

    @Override
    public ItemStack getPrimaryGuiIcon() {
        return getItemStack();
    }
}
