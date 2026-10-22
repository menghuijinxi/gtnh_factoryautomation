package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.world.BlockEvent;

import com.gtnewhorizon.structurelib.structure.IItemSource;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.ae.wireless.TileNetworkAccessPoint;
import dev.gtnh.factoryautomation.gui.ContainerBlueprint;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

/** Commit the subset supported by current materials, with rollback and payments limited to that subset. */
public final class BlueprintPlacement {

    private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<BlueprintBuild> BUILD = new ThreadLocal<>();

    private BlueprintPlacement() {}

    public static boolean active() {
        return Boolean.TRUE.equals(ACTIVE.get());
    }

    static boolean partial() {
        return BUILD.get() != null && !BUILD.get().complete;
    }

    /** All projection placement entry points share the tool's confirmation preference. */
    public static void use(EntityPlayerMP player, BlockPos updateSource) {
        ItemStack tool = player.getHeldItem();
        if (!BlueprintTool.isTool(tool) || !BlueprintTool.canProject(tool)) return;
        try {
            BlueprintData data = BlueprintTool.read(tool);
            if (data == null) return;
            int rotation = BlueprintTool.projectionRotation(player, tool, data);
            BlockPos origin = BlueprintTool.anchor(player, tool, data, rotation);
            if (BlueprintTool.confirmsPlacement(tool)) {
                player.openGui(FactoryAutomation.instance, 6, player.worldObj, origin.x, origin.y, origin.z);
                if (updateSource != null && player.openContainer instanceof ContainerBlueprint confirmation)
                    confirmation.offerBlueprintUpdate(updateSource);
                return;
            }
            BlueprintPlan plan = new BlueprintPlan(player, data, origin, rotation);
            plan.query(player);
            if (!plan.bill.sufficient()) {
                player.addChatMessage(
                    new ChatComponentTranslation("factoryautomation.blueprint.missing_chat", plan.bill.missing()));
                for (BlueprintBill.Entry entry : plan.bill.entries)
                    if (entry.required > entry.available) player.addChatMessage(
                        new ChatComponentTranslation(
                            "factoryautomation.blueprint.missing_item",
                            entry.item.func_151000_E(),
                            entry.required - entry.available));
            }
            Result result = execute(player, plan);
            player.addChatMessage(
                new ChatComponentTranslation(
                    "factoryautomation.blueprint." + (result.complete ? "complete" : "partial"),
                    result.placed));
        } catch (RuntimeException failure) {
            for (net.minecraft.util.IChatComponent line : BlueprintSummary.chatMessages(failure))
                player.addChatMessage(line);
            FactoryAutomation.LOG.warn("Blueprint placement rejected", failure);
        }
    }

    public static Result execute(EntityPlayerMP player, BlueprintPlan approved) {
        if (active() || player.worldObj.captureBlockSnapshots)
            throw new IllegalArgumentException("factoryautomation.blueprint.busy");
        BlueprintPlan plan = new BlueprintPlan(
            player,
            approved.data,
            approved.origin,
            approved.rotation,
            approved.selection,
            approved.operation);
        if (!approved.equivalent(plan)) throw new IllegalArgumentException("factoryautomation.blueprint.changed");
        plan.query(player);
        BlueprintBuild build = new BlueprintBuild(plan);
        if (build.changes.isEmpty()) return new Result(false, 0);
        World world = player.worldObj;
        Map<BlockPos, Backup> backups = new LinkedHashMap<>();
        List<ItemStack> payments = new ArrayList<>();
        List<ItemStack> unused = new ArrayList<>();
        List<BlockPos> touched = new ArrayList<>();
        String stage = "prepare";
        BlueprintPlan.Change current = null;
        ACTIVE.set(true);
        BUILD.set(build);
        try {
            for (BlueprintPlan.Change change : build.changes) {
                current = change;
                BlockPos p = change.position;
                if (!change.same && !change.old.air()
                    && MinecraftForge.EVENT_BUS.post(
                        new BlockEvent.BreakEvent(
                            p.x,
                            p.y,
                            p.z,
                            world,
                            world.getBlock(p.x, p.y, p.z),
                            world.getBlockMetadata(p.x, p.y, p.z),
                            player)))
                    throw BlueprintState.error("permission", p);
                backups.put(p, new Backup(world, p));
            }
            current = null;
            BlueprintPlan afterEvents = new BlueprintPlan(
                player,
                plan.data,
                plan.origin,
                plan.rotation,
                plan.selection,
                plan.operation);
            if (!plan.equivalent(afterEvents))
                throw new IllegalArgumentException("factoryautomation.blueprint.changed");
            if (!player.capabilities.isCreativeMode) {
                stage = "materials";
                current = null;
                IItemSource source = IItemSource.fromPlayer(player);
                for (BlueprintBill.Entry entry : build.bill.entries) {
                    Map<ItemStack, Integer> supplied = source
                        .take(stack -> BlueprintState.matches(entry.item, stack), false, entry.required);
                    for (Map.Entry<ItemStack, Integer> stock : supplied.entrySet()) {
                        if (stock.getValue() == null || stock.getValue() <= 0) continue;
                        ItemStack item = stock.getKey()
                            .copy();
                        item.stackSize = stock.getValue();
                        payments.add(item);
                    }
                    if (BlueprintBill.amount(supplied, entry.item) != entry.required)
                        throw new IllegalArgumentException("factoryautomation.blueprint.missing");
                }
            }
            stage = "prepare";
            if (!plan.equivalent(
                new BlueprintPlan(player, plan.data, plan.origin, plan.rotation, plan.selection, plan.operation)))
                throw new IllegalArgumentException("factoryautomation.blueprint.changed");
            world.captureBlockSnapshots = true;
            stage = "blocks";
            // Establish the entire structure before configuring inventories and notifying its neighbors.
            for (BlueprintPlan.Change change : build.changes) {
                current = change;
                BlockPos p = change.position;
                touched.add(p);
                BlueprintState.clearContents(world.getTileEntity(p.x, p.y, p.z));
                if (change.same) continue;
                if (world.getTileEntity(p.x, p.y, p.z) instanceof TileNetworkAccessPoint point) point.broken();
                world.removeTileEntity(p.x, p.y, p.z);
                if (!world.setBlockToAir(p.x, p.y, p.z) && !world.isAirBlock(p.x, p.y, p.z))
                    throw BlueprintState.error("placement", p);
                if (change.target.air()) continue;
                ItemStack item = change.target.material.copy();
                item.stackSize = 1;
                Block target = (Block) Block.blockRegistry.getObject(change.target.block);
                if (target == null) throw BlueprintState.error("unsupported", p);
                boolean placed = BlueprintParts.isMultipart(change.target.settings)
                    ? world.setBlock(p.x, p.y, p.z, target, change.target.meta, 2)
                    : item.getItem() instanceof ItemBlock blockItem && blockItem
                        .placeBlockAt(item, player, world, p.x, p.y, p.z, 1, 0.5F, 0.5F, 0.5F, change.target.meta);
                if (!placed) throw BlueprintState.error("placement", p);
                if (world.getBlock(p.x, p.y, p.z) != target) throw BlueprintState.error("placement", p);
                // Native placement may initialize directional metadata; the blueprint specifies the saved orientation.
                world.setBlockMetadataWithNotify(p.x, p.y, p.z, change.target.meta, 2);
            }
            List<BlockSnapshot> snapshots = new ArrayList<>();
            for (BlueprintPlan.Change change : build.changes) {
                current = change;
                BlockPos p = change.position;
                if (!change.target.air()) {
                    TileEntity tile = world.getTileEntity(p.x, p.y, p.z);
                    stage = "configuration";
                    BlueprintState.apply(tile, change.target.settings, player, plan.rotation);
                    stage = "inventory";
                    BlueprintState.restoreContents(tile, change.target.settings);
                    stage = "configuration";
                    if (!BlueprintParts.isMultipart(change.target.settings))
                        BlueprintState.applyAeSettings(tile, change.target.settings);
                }
                if (!plan.removing()) {
                    stage = "permission";
                    BlockSnapshot snapshot = backups.get(p)
                        .snapshot(world, p);
                    snapshots.add(snapshot);
                    if (MinecraftForge.EVENT_BUS
                        .post(new BlockEvent.PlaceEvent(snapshot, backups.get(p).block, player)))
                        throw BlueprintState.error("permission", p);
                }
            }
            if (snapshots.size() > 1 && MinecraftForge.EVENT_BUS.post(
                new BlockEvent.MultiPlaceEvent(snapshots, backups.get(build.changes.get(0).position).block, player)))
                throw new IllegalArgumentException("factoryautomation.blueprint.permission");
            // All masters must finish configuration before mirrors cache their new MetaTileEntity instances.
            stage = "configuration";
            for (BlueprintPlan.Change change : build.changes) {
                current = change;
                BlockPos p = change.position;
                BlueprintInputMirror.finish(world.getTileEntity(p.x, p.y, p.z), change.target.settings);
            }
            for (BlueprintPlan.Change change : build.changes) {
                current = change;
                stage = "verification";
                BlueprintData.Cell actual = BlueprintState.capture(world, change.position, change.position, player);
                if (!BlueprintState.restored(change.target, actual))
                    throw BlueprintState.error("placement", change.position);
            }
            if (!plan.removing() && plan.data.machineCapture && build.complete && plan.selection.allSelected()) {
                stage = "structure";
                BlockPos p = plan.data.place(new BlockPos(0, 0, 0), plan.origin, plan.rotation);
                current = build.changes.stream()
                    .filter(change -> change.position.equals(p))
                    .findFirst()
                    .orElse(null);
                TileEntity controller = world.getTileEntity(p.x, p.y, p.z);
                if (!(controller instanceof BaseMetaTileEntity base)
                    || !(base.getMetaTileEntity() instanceof MTEMultiBlockBase machine))
                    throw BlueprintState.error("placement", p);
                if (!machine.checkStructure(true, base)) throw BlueprintState.error("unformed", p);
                if (machine instanceof gtnhintergalactic.tile.multi.elevator.TileEntitySpaceElevator elevator)
                    BlueprintElevatorModules.verify(elevator);
            }
            // Missing expansion cards can leave some paid inventory slots inaccessible. Return those items.
            stage = "materials";
            current = null;
            build.recount();
            if (!player.capabilities.isCreativeMode) unused.addAll(unusedPayments(payments, build.bill));
            payments.clear();
            // Capture before neighbor callbacks can move items or start work; undo settles subsequent changes.
            if (plan.removing()) BlueprintUndo.forget(player);
            else BlueprintUndo.remember(player, backups, build.bill, build.returns);
        } catch (RuntimeException failure) {
            RuntimeException reported = failure;
            try {
                BlueprintFailure detailed = BlueprintFailure.building(failure, stage, world, current);
                reported = detailed;
                FactoryAutomation.LOG.warn("Blueprint build failed: {}", detailed.details(), failure);
            } catch (RuntimeException diagnosticFailure) {
                // A third-party display-name or tile accessor must never prevent rollback or the material refund.
                FactoryAutomation.LOG.warn(
                    "Blueprint build failed during {} at {}",
                    stage,
                    current == null ? plan.origin : current.position,
                    failure);
                FactoryAutomation.LOG.warn("Blueprint failure details could not be read", diagnosticFailure);
            }
            boolean restored = true;
            Collections.reverse(touched);
            for (BlockPos p : touched) {
                try {
                    backups.get(p)
                        .restore(world, p);
                } catch (RuntimeException restoreFailure) {
                    restored = false;
                    FactoryAutomation.LOG.error("Blueprint rollback failed at {}", p, restoreFailure);
                }
            }
            // Do not refund paid materials while a failed rollback may still retain them in the world.
            if (restored) for (ItemStack item : payments) give(player, item);
            else throw new IllegalArgumentException("factoryautomation.blueprint.rollback", failure);
            throw reported;
        } finally {
            try {
                world.captureBlockSnapshots = false;
                List<BlockSnapshot> captured = new ArrayList<>(world.capturedBlockSnapshots);
                world.capturedBlockSnapshots.clear();
                for (BlockSnapshot snapshot : captured) try {
                    world.markAndNotifyBlock(
                        snapshot.x,
                        snapshot.y,
                        snapshot.z,
                        null,
                        snapshot.getReplacedBlock(),
                        world.getBlock(snapshot.x, snapshot.y, snapshot.z),
                        3);
                } catch (RuntimeException notificationFailure) {
                    FactoryAutomation.LOG.error("Blueprint block notification failed", notificationFailure);
                }
                for (BlockPos p : backups.keySet()) {
                    try {
                        world.markBlockForUpdate(p.x, p.y, p.z);
                        world.notifyBlocksOfNeighborChange(p.x, p.y, p.z, world.getBlock(p.x, p.y, p.z));
                        GregTechAPI.causeMachineUpdate(world, p.x, p.y, p.z);
                    } catch (RuntimeException notificationFailure) {
                        FactoryAutomation.LOG
                            .error("Blueprint neighbor notification failed at {}", p, notificationFailure);
                    }
                }
                BlueprintElevatorModules.refresh(world, touched);
            } finally {
                ACTIVE.remove();
                BUILD.remove();
            }
        }
        // Refund old resources only after the world transaction commits. A refund must never trigger world rollback.
        for (BlueprintBill.Entry entry : build.returns.entries) {
            ItemStack item = entry.item.copy();
            item.stackSize = entry.required;
            give(player, item);
        }
        for (ItemStack item : unused) give(player, item);
        return new Result(build.complete, build.changes.size());
    }

    private static List<ItemStack> unusedPayments(List<ItemStack> payments, BlueprintBill bill) {
        BlueprintBill remaining = new BlueprintBill();
        for (BlueprintBill.Entry entry : bill.entries) remaining.add(entry.item, entry.required);
        List<ItemStack> unused = new ArrayList<>();
        for (ItemStack payment : payments) {
            int used = 0;
            for (BlueprintBill.Entry entry : remaining.entries) if (BlueprintState.matches(entry.item, payment)) {
                used = Math.min(payment.stackSize, entry.required);
                entry.required -= used;
                break;
            }
            if (used < payment.stackSize) {
                ItemStack refund = payment.copy();
                refund.stackSize -= used;
                unused.add(refund);
            }
        }
        for (BlueprintBill.Entry entry : remaining.entries)
            if (entry.required > 0) throw new IllegalArgumentException("factoryautomation.blueprint.missing");
        return unused;
    }

    public static final class Result {

        public final boolean complete;
        public final int placed;

        private Result(boolean complete, int placed) {
            this.complete = complete;
            this.placed = placed;
        }
    }

    public static void give(EntityPlayerMP player, ItemStack stack) {
        while (stack.stackSize > 0) {
            ItemStack part = stack.copy();
            part.stackSize = Math.min(stack.getMaxStackSize(), stack.stackSize);
            stack.stackSize -= part.stackSize;
            player.inventory.addItemStackToInventory(part);
            if (part.stackSize > 0) player.dropPlayerItemWithRandomChoice(part, false);
        }
        player.inventory.markDirty();
        player.inventoryContainer.detectAndSendChanges();
    }

    static final class Backup {

        final Block block;
        final int meta;
        final NBTTagCompound state;

        Backup(World world, BlockPos p) {
            block = world.getBlock(p.x, p.y, p.z);
            meta = world.getBlockMetadata(p.x, p.y, p.z);
            TileEntity tile = world.getTileEntity(p.x, p.y, p.z);
            state = tile == null ? null : BlueprintState.full(tile);
        }

        BlockSnapshot snapshot(World world, BlockPos p) {
            return new BlockSnapshot(
                world,
                p.x,
                p.y,
                p.z,
                block,
                meta,
                state == null ? null : (NBTTagCompound) state.copy());
        }

        void restore(World world, BlockPos p) {
            world.removeTileEntity(p.x, p.y, p.z);
            world.setBlock(p.x, p.y, p.z, block, meta, 2);
            world.removeTileEntity(p.x, p.y, p.z);
            if (state != null) {
                TileEntity tile = block.createTileEntity(world, meta);
                if (tile == null) throw BlueprintState.error("rollback", p);
                tile.setWorldObj(world);
                tile.readFromNBT((NBTTagCompound) state.copy());
                world.setTileEntity(p.x, p.y, p.z, tile);
                tile.markDirty();
            }
            if (world.getBlock(p.x, p.y, p.z) != block || world.getBlockMetadata(p.x, p.y, p.z) != meta)
                throw BlueprintState.error("rollback", p);
        }
    }
}
