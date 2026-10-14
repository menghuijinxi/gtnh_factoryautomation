package dev.gtnh.factoryautomation.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.ae.diagnostic.StorageDiagnostics;
import dev.gtnh.factoryautomation.item.HeldToolSession;
import dev.gtnh.factoryautomation.network.StorageDiagnosticNetwork;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

public final class ContainerStorageDiagnostic extends Container {

    private final EntityPlayerMP owner;
    private final HeldToolSession session;
    private final BlockPos origin;
    private StorageDiagnostics.Report report;
    private long lastScan;
    private int page;

    public ContainerStorageDiagnostic(EntityPlayerMP owner, BlockPos origin) {
        this.owner = owner;
        this.origin = origin;
        session = owner == null ? null : new HeldToolSession(owner.getHeldItem(), owner.inventory.currentItem);
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        ItemStack held = player.getHeldItem();
        if (held == null || held.getItem() != FactoryAutomation.storageDiagnostic) return false;
        return owner == null || player == owner && session.matches(held, player.inventory.currentItem)
            && player.worldObj.blockExists(origin.x, origin.y, origin.z)
            && player.getDistanceSq(origin.x + 0.5, origin.y + 0.5, origin.z + 0.5) <= 64;
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (owner != null && report == null && canInteractWith(owner)) refresh();
    }

    @Override
    public boolean enchantItem(EntityPlayer player, int action) {
        if (owner == null || player != owner || !canInteractWith(player)) return false;
        if (action == 0) {
            if (System.nanoTime() - lastScan < 1_000_000_000L) return false;
            refresh();
        } else if (report != null && (action == 1 || action == 2)) {
            page = Math.max(0, Math.min(pages() - 1, page + (action == 1 ? -1 : 1)));
            send();
        } else return false;
        return true;
    }

    private void refresh() {
        lastScan = System.nanoTime();
        TileEntity tile = owner.worldObj.getTileEntity(origin.x, origin.y, origin.z);
        try {
            report = StorageDiagnostics.scan(tile, owner);
        } catch (RuntimeException e) {
            FactoryAutomation.LOG.warn("AE storage diagnostics failed at {}", origin, e);
            report = new StorageDiagnostics.Report();
            report.error = "failed";
        }
        page = 0;
        send();
    }

    private int pages() {
        return Math.max(1, (report.rows.size() + StorageDiagnostics.PAGE_SIZE - 1) / StorageDiagnostics.PAGE_SIZE);
    }

    private void send() {
        if (!report.mayView(owner)) {
            report = new StorageDiagnostics.Report();
            report.error = "permission";
            page = 0;
        }
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("window", windowId);
        tag.setInteger("page", page);
        tag.setInteger("pages", pages());
        tag.setInteger("grids", report.grids);
        tag.setInteger("buses", report.buses);
        tag.setInteger("groups", report.groups);
        tag.setInteger("count", report.rows.size());
        tag.setInteger("skipped", report.skipped);
        tag.setBoolean("limited", report.limited);
        tag.setString("error", report.error);
        NBTTagList all = new NBTTagList();
        java.util.Set<String> added = new java.util.LinkedHashSet<>();
        for (NBTTagCompound row : report.rows) {
            String coordinate = row.getInteger(
                "dim") + ":" + row.getInteger("x") + ":" + row.getInteger("y") + ":" + row.getInteger("z");
            if (added.add(coordinate)) all.appendTag(
                StorageDiagnostics
                    .location(row.getInteger("x"), row.getInteger("y"), row.getInteger("z"), row.getInteger("dim")));
        }
        tag.setTag("all", all);
        NBTTagList rows = new NBTTagList();
        for (int i = page * StorageDiagnostics.PAGE_SIZE; i
            < Math.min(report.rows.size(), (page + 1) * StorageDiagnostics.PAGE_SIZE); i++)
            rows.appendTag(
                report.rows.get(i)
                    .copy());
        tag.setTag("rows", rows);
        StorageDiagnosticNetwork.send(tag, owner);
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int slot) {
        return null;
    }
}
