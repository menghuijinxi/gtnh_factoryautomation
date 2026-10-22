package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.world.BlockEvent;

import com.gtnewhorizon.structurelib.structure.IItemSource;

import appeng.tile.networking.TileCableBus;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.ae.wireless.TileNetworkAccessPoint;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;

/** One server-owned placement journal per player. Never persisted into a tool or accepted from a client. */
public final class BlueprintUndo {

    private static final Map<UUID, Journal> LAST = new LinkedHashMap<>();
    private static boolean restoring;

    private BlueprintUndo() {}

    static void remember(EntityPlayerMP player, Map<BlockPos, BlueprintPlacement.Backup> before, BlueprintBill paid,
        BlueprintBill returned) {
        forget(player);
        if (!BlueprintTool.isTool(player.getHeldItem()) || before.isEmpty()) return;
        try {
            Journal journal = new Journal(player, before, paid, returned);
            LAST.put(player.getUniqueID(), journal);
        } catch (RuntimeException failure) {
            // Placement has already committed. Failure to capture an undo journal must not undo or refund it.
            FactoryAutomation.LOG.warn("Could not record blueprint undo", failure);
        }
    }

    public static void forget(EntityPlayerMP player) {
        LAST.remove(player.getUniqueID());
    }

    public static void clear() {
        LAST.clear();
    }

    public static void tick() {
        for (Journal journal : new ArrayList<>(LAST.values())) {
            EntityPlayerMP player = journal.player;
            if (player.isDead || player.playerNetServerHandler == null
                || player.playerNetServerHandler.netManager == null
                || !player.playerNetServerHandler.netManager.isChannelOpen()) {
                forget(player);
                continue;
            }
        }
    }

    public static boolean execute(EntityPlayerMP player) {
        if (!BlueprintTool.isTool(player.getHeldItem()) || player.openContainer != player.inventoryContainer)
            return false;
        Journal journal = LAST.get(player.getUniqueID());
        try {
            if (journal == null) throw error("undo_none");
            journal.undo();
            forget(player);
            player.addChatMessage(new ChatComponentTranslation("factoryautomation.blueprint.undo_complete"));
            return true;
        } catch (RuntimeException failure) {
            for (net.minecraft.util.IChatComponent line : BlueprintSummary.chatMessages(failure))
                player.addChatMessage(line);
            return false;
        }
    }

    private static IllegalArgumentException error(String key) {
        return new IllegalArgumentException("factoryautomation.blueprint." + key);
    }

    private static boolean running(TileEntity tile) {
        if (tile == null) return false;
        NBTTagCompound state = BlueprintState.full(tile);
        // ME hatches use their active flag for network connectivity, independently of recipe processing.
        boolean active = tile instanceof BaseMetaTileEntity base
            ? !(base.getMetaTileEntity() instanceof MTEHatch) && base.isActive() || base.getProgress() > 0
                || base.getMaxProgress() > 0
            : state.getBoolean("mActive");
        return active || state.getInteger("mMaxProgresstime") > 0
            || state.getInteger("mProgresstime") > 0
            || state.getInteger("mOutputItemsLength") > 0
            || state.getInteger("mOutputFluidsLength") > 0
            || state.getShort("BurnTime") > 0
            || state.getShort("CookTime") > 0;
    }

    private static final class Entry {

        final BlueprintPlacement.Backup before;
        final BlueprintData.Cell placed;
        TileEntity tile;
        final NBTTagCompound fluids;

        Entry(EntityPlayerMP player, BlockPos p, BlueprintPlacement.Backup before) {
            this.before = before;
            tile = player.worldObj.getTileEntity(p.x, p.y, p.z);
            placed = BlueprintState.capture(player.worldObj, p, p, player);
            fluids = fluids(tile);
        }
    }

    private static NBTTagCompound fluids(TileEntity tile) {
        NBTTagCompound state = tile == null ? new NBTTagCompound() : BlueprintState.full(tile);
        NBTTagCompound result = new NBTTagCompound();
        for (String key : new String[] { "mFluid", "mFluidOut", "mOutputFluid", "mStoredSteam" })
            if (state.hasKey(key)) result.setTag(
                key,
                state.getTag(key)
                    .copy());
        recordTanks(tile, result);
        if (tile instanceof TileCableBus bus)
            for (net.minecraftforge.common.util.ForgeDirection side : net.minecraftforge.common.util.ForgeDirection
                .values()) {
                    NBTTagCompound part = new NBTTagCompound();
                    recordTanks(
                        bus.getCableBus()
                            .getPart(side),
                        part);
                    if (!part.hasNoTags()) result.setTag("part" + side.ordinal(), part);
                }
        return result;
    }

    private static void recordTanks(Object host, NBTTagCompound result) {
        if (host instanceof net.minecraftforge.fluids.IFluidHandler handler) {
            net.minecraft.nbt.NBTTagList tanks = new net.minecraft.nbt.NBTTagList();
            for (net.minecraftforge.common.util.ForgeDirection side : net.minecraftforge.common.util.ForgeDirection
                .values()) {
                net.minecraftforge.fluids.FluidTankInfo[] info = handler.getTankInfo(side);
                if (info == null) continue;
                for (net.minecraftforge.fluids.FluidTankInfo tank : info) if (tank != null && tank.fluid != null)
                    tanks.appendTag(tank.fluid.writeToNBT(new NBTTagCompound()));
            }
            result.setTag("tanks", tanks);
        }
    }

    private static final class Journal {

        final EntityPlayerMP player;
        final World world;
        final boolean creative;
        final Map<BlockPos, Entry> entries = new LinkedHashMap<>();
        final BlueprintBill paid = new BlueprintBill();
        final BlueprintBill returned = new BlueprintBill();

        Journal(EntityPlayerMP player, Map<BlockPos, BlueprintPlacement.Backup> before, BlueprintBill paid,
            BlueprintBill returned) {
            this.player = player;
            world = player.worldObj;
            creative = player.capabilities.isCreativeMode;
            for (Map.Entry<BlockPos, BlueprintPlacement.Backup> entry : before.entrySet())
                entries.put(entry.getKey(), new Entry(player, entry.getKey(), entry.getValue()));
            for (BlueprintBill.Entry entry : paid.entries) this.paid.add(entry.item, entry.required);
            for (BlueprintBill.Entry entry : returned.entries) this.returned.add(entry.item, entry.required);
        }

        void validate(Map<BlockPos, BlueprintData.Cell> observed) {
            if (player.worldObj != world || creative != player.capabilities.isCreativeMode) throw error("undo_changed");
            for (Map.Entry<BlockPos, Entry> saved : entries.entrySet()) {
                BlockPos p = saved.getKey();
                Entry entry = saved.getValue();
                if (!world.blockExists(p.x, p.y, p.z) || world.getTileEntity(p.x, p.y, p.z) != entry.tile)
                    throw BlueprintState.error("undo_changed", p);
                // Check current work, including buffered recipe outputs. Stopping safely allows a later retry.
                if (running(entry.tile)) throw BlueprintState.error("undo_running", p);
                if (!world.canMineBlock(player, p.x, p.y, p.z)
                    || !player.canPlayerEdit(p.x, p.y, p.z, 1, player.getHeldItem()))
                    throw BlueprintState.error("permission", p);
                BlueprintData.Cell actual = BlueprintState.capture(world, p, p, player);
                if (!BlueprintState.same(entry.placed, actual) || !entry.fluids.equals(fluids(entry.tile)))
                    throw BlueprintState.error("undo_changed", p);
                BlueprintData.Cell previous = observed.putIfAbsent(p, actual);
                if (previous != null && !previous.write()
                    .equals(actual.write())) throw BlueprintState.error("undo_changed", p);
            }
        }

        void undo() {
            if (restoring || BlueprintPlacement.active() || world.captureBlockSnapshots) throw error("busy");
            Map<BlockPos, BlueprintData.Cell> observed = new LinkedHashMap<>();
            validate(observed);
            for (Map.Entry<BlockPos, Entry> saved : entries.entrySet()) {
                BlockPos p = saved.getKey();
                if (!world.isAirBlock(p.x, p.y, p.z) && MinecraftForge.EVENT_BUS.post(
                    new BlockEvent.BreakEvent(
                        p.x,
                        p.y,
                        p.z,
                        world,
                        world.getBlock(p.x, p.y, p.z),
                        world.getBlockMetadata(p.x, p.y, p.z),
                        player)))
                    throw BlueprintState.error("permission", p);
            }
            validate(observed);
            BlueprintBill refund = new BlueprintBill(), reclaim = new BlueprintBill();
            for (BlueprintBill.Entry entry : paid.entries) refund.add(entry.item, entry.required);
            for (BlueprintBill.Entry entry : returned.entries) reclaim.add(entry.item, entry.required);
            // Refund current physical contents, rather than recreating ingredients already used by a finished recipe.
            for (Map.Entry<BlockPos, Entry> saved : entries.entrySet()) BlueprintReconciliation
                .compare(observed.get(saved.getKey()).settings, saved.getValue().placed.settings, refund, reclaim);
            for (BlueprintBill.Entry give : refund.entries)
                for (BlueprintBill.Entry take : reclaim.entries) if (BlueprintState.matches(give.item, take.item)) {
                    int cancel = Math.min(give.required, take.required);
                    give.required -= cancel;
                    take.required -= cancel;
                }
            reclaim.entries.removeIf(entry -> entry.required == 0);
            refund.entries.removeIf(entry -> entry.required == 0);
            reclaim.query(creative ? null : IItemSource.fromPlayer(player), creative);
            if (!reclaim.sufficient()) throw error("undo_returns_missing");
            List<ItemStack> reclaimed = new ArrayList<>();
            Map<BlockPos, BlueprintPlacement.Backup> forward = new LinkedHashMap<>();
            List<BlockPos> touched = new ArrayList<>();
            restoring = true;
            world.captureBlockSnapshots = true;
            try {
                if (!creative) for (BlueprintBill.Entry entry : reclaim.entries) {
                    Map<ItemStack, Integer> taken = IItemSource.fromPlayer(player)
                        .take(item -> BlueprintState.matches(entry.item, item), false, entry.required);
                    for (Map.Entry<ItemStack, Integer> stock : taken.entrySet())
                        if (stock.getValue() != null && stock.getValue() > 0) {
                            ItemStack item = stock.getKey()
                                .copy();
                            item.stackSize = stock.getValue();
                            reclaimed.add(item);
                        }
                    if (BlueprintBill.amount(taken, entry.item) != entry.required) throw error("undo_returns_missing");
                }
                validate(observed);
                List<BlockSnapshot> snapshots = new ArrayList<>();
                for (Map.Entry<BlockPos, Entry> saved : entries.entrySet()) {
                    BlockPos p = saved.getKey();
                    forward.put(p, new BlueprintPlacement.Backup(world, p));
                    touched.add(p);
                    if (world.getTileEntity(p.x, p.y, p.z) instanceof TileNetworkAccessPoint point) point.broken();
                    BlueprintState.clearContents(world.getTileEntity(p.x, p.y, p.z));
                    saved.getValue().before.restore(world, p);
                    BlockSnapshot snapshot = forward.get(p)
                        .snapshot(world, p);
                    snapshots.add(snapshot);
                    if (MinecraftForge.EVENT_BUS
                        .post(new BlockEvent.PlaceEvent(snapshot, forward.get(p).block, player)))
                        throw BlueprintState.error("permission", p);
                }
                if (snapshots.size() > 1 && MinecraftForge.EVENT_BUS.post(
                    new BlockEvent.MultiPlaceEvent(
                        snapshots,
                        forward.values()
                            .iterator()
                            .next().block,
                        player)))
                    throw error("permission");
            } catch (RuntimeException failure) {
                boolean restored = true;
                java.util.Collections.reverse(touched);
                for (BlockPos p : touched) try {
                    forward.get(p)
                        .restore(world, p);
                    entries.get(p).tile = world.getTileEntity(p.x, p.y, p.z);
                } catch (RuntimeException rollback) {
                    restored = false;
                    FactoryAutomation.LOG.error("Blueprint undo rollback failed at {}", p, rollback);
                }
                if (restored) for (ItemStack item : reclaimed) BlueprintPlacement.give(player, item);
                else {
                    forget(player);
                    throw error("rollback");
                }
                throw failure;
            } finally {
                world.captureBlockSnapshots = false;
                world.capturedBlockSnapshots.clear();
                restoring = false;
                for (BlockPos p : touched) try {
                    world.markBlockForUpdate(p.x, p.y, p.z);
                    world.notifyBlocksOfNeighborChange(p.x, p.y, p.z, world.getBlock(p.x, p.y, p.z));
                    GregTechAPI.causeMachineUpdate(world, p.x, p.y, p.z);
                } catch (RuntimeException notificationFailure) {
                    FactoryAutomation.LOG.error("Blueprint undo notification failed at {}", p, notificationFailure);
                }
                BlueprintElevatorModules.refresh(world, touched);
            }
            forget(player);
            if (!creative) for (BlueprintBill.Entry entry : refund.entries) {
                ItemStack item = entry.item.copy();
                item.stackSize = entry.required;
                BlueprintPlacement.give(player, item);
            }
        }
    }
}
