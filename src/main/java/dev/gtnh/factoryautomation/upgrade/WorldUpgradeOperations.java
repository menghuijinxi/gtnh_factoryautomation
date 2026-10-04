package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.world.BlockEvent;

import com.gtnewhorizon.structurelib.structure.IItemSource;

import dev.gtnh.factoryautomation.FactoryAutomation;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.common.blocks.ItemMachines;

/** Server-thread world adapter. Stores full source snapshots only for rollback, never for cross-tier migration. */
final class WorldUpgradeOperations implements UpgradeTransaction.Operations {

    private final EntityPlayerMP player;
    private final World world;
    private final UpgradePreview plan;
    private final GregTechUpgradeDetector detector;
    private final Map<BlockPos, Backup> backups = new LinkedHashMap<>();
    private final List<ItemStack> escrow = new ArrayList<>();
    private final Set<BlockPos> changedByUs = new HashSet<>();

    WorldUpgradeOperations(EntityPlayerMP player, UpgradePreview plan, GregTechUpgradeDetector detector) {
        this.player = player;
        this.world = player.worldObj;
        this.plan = plan;
        this.detector = detector;
    }

    static void inspect(EntityPlayerMP player, BlockPos p, ItemStack target) throws UpgradeException {
        World world = player.worldObj;
        if (!world.blockExists(p.x, p.y, p.z)) throw new UpgradeException(UpgradeFailure.UNLOADED);
        if (!world.canMineBlock(player, p.x, p.y, p.z)
            || !player.canPlayerEdit(p.x, p.y, p.z, 1, player.getHeldItem())) {
            throw new UpgradeException(UpgradeFailure.PERMISSION);
        }
        TileEntity tile = world.getTileEntity(p.x, p.y, p.z);
        if (target.getItem() instanceof ItemMachines) {
            if (!(tile instanceof BaseMetaTileEntity)) throw new UpgradeException(UpgradeFailure.MACHINE_ADAPTER);
            MachineStateAdapter.validate((BaseMetaTileEntity) tile, target, player);
        } else {
            Block block = Block.getBlockFromItem(target.getItem());
            if (!(target.getItem() instanceof ItemBlock) || block == null
                || tile != null
                || block.hasTileEntity(target.getItemDamage())) throw new UpgradeException(UpgradeFailure.UNSUPPORTED);
        }
    }

    @Override
    public void validate(BlockPos p) throws UpgradeException {
        inspect(player, p, plan.target);
        if (MinecraftForge.EVENT_BUS.post(
            new BlockEvent.BreakEvent(
                p.x,
                p.y,
                p.z,
                world,
                world.getBlock(p.x, p.y, p.z),
                world.getBlockMetadata(p.x, p.y, p.z),
                player))) {
            throw new UpgradeException(UpgradeFailure.PERMISSION);
        }
        // Event listeners can change the world. Validate identity and state again after posting the event.
        DetectionResult result = detector.detect(world, p.x, p.y, p.z);
        if (result.getSource() == null || !result.getSource()
            .getKey()
            .equals(
                plan.detection.getSource()
                    .getKey())) {
            throw new UpgradeException(UpgradeFailure.CHANGED);
        }
        inspect(player, p, plan.target);
        backups.put(p, new Backup(world, p));
    }

    @Override
    public int take(int requested) throws UpgradeException {
        try {
            IItemSource source = IItemSource.fromPlayer(player);
            if (UpgradeService.count(source.take(UpgradeService.materialFilter(plan.target), true, requested))
                < requested) {
                return 0;
            }
            int taken = 0;
            // Record each successful extraction before asking a provider for more.
            // If a later call throws, earlier confirmed extractions can still be refunded.
            while (taken < requested) {
                Map<ItemStack, Integer> extracted = source.take(UpgradeService.materialFilter(plan.target), false, 1);
                int amount = UpgradeService.count(extracted);
                for (Map.Entry<ItemStack, Integer> entry : extracted.entrySet()) {
                    ItemStack stack = entry.getKey()
                        .copy();
                    stack.stackSize = entry.getValue();
                    escrow.add(stack);
                }
                taken += amount;
                if (amount == 0) break;
            }
            return taken;
        } catch (RuntimeException e) {
            FactoryAutomation.LOG.error("Material provider failed during extraction at {}", plan.origin, e);
            refund(
                escrow.stream()
                    .mapToInt(stack -> stack.stackSize)
                    .sum());
            throw new UpgradeException(UpgradeFailure.MATERIAL_ERROR);
        }
    }

    @Override
    public void refund(int count) {
        for (ItemStack stack : escrow) {
            int returned = Math.min(count, stack.stackSize);
            if (returned > 0) {
                ItemStack refund = stack.copy();
                refund.stackSize = returned;
                give(refund);
                stack.stackSize -= returned;
                count -= returned;
            }
        }
    }

    @Override
    public void replace(BlockPos p) throws UpgradeException {
        Backup backup = backups.get(p);
        // A previous event or an inventory extractor may have changed a later member of this group.
        if (!backup.matches(world, p)) throw new UpgradeException(UpgradeFailure.CHANGED);
        try {
            boolean machine = plan.target.getItem() instanceof ItemMachines;
            Block block = machine ? GregTechAPI.sBlockMachines : Block.getBlockFromItem(plan.target.getItem());
            int meta = machine ? GregTechAPI.METATILEENTITIES[plan.target.getItemDamage()].getTileEntityBaseType()
                : ((ItemBlock) plan.target.getItem()).getMetadata(plan.target.getItemDamage());
            TileEntity newTile = machine ? MachineStateAdapter.create(world, p, plan.target, backup.nbt) : null;
            // Rebuild the tile even when two tiers share the same world block and base metadata.
            changedByUs.add(p);
            world.removeTileEntity(p.x, p.y, p.z);
            world.setBlock(p.x, p.y, p.z, block, meta, 3);
            if (world.getBlock(p.x, p.y, p.z) != block || world.getBlockMetadata(p.x, p.y, p.z) != meta) {
                throw new UpgradeException(UpgradeFailure.PLACEMENT);
            }
            if (newTile != null) {
                world.removeTileEntity(p.x, p.y, p.z);
                world.setTileEntity(p.x, p.y, p.z, newTile);
                newTile.markDirty();
            }
            DetectionResult placed = detector.detect(world, p.x, p.y, p.z);
            if (placed.getSource() == null || !placed.getSource()
                .getKey()
                .equals(
                    plan.detection.getCandidates()
                        .get(0)
                        .getKey()))
                throw new UpgradeException(UpgradeFailure.PLACEMENT);
        } catch (RuntimeException e) {
            FactoryAutomation.LOG.error("Could not replace upgrade block at {}", p, e);
            throw new UpgradeException(UpgradeFailure.PLACEMENT);
        }
    }

    @Override
    public void approvePlacement(List<BlockPos> positions) throws UpgradeException {
        List<BlockSnapshot> snapshots = new ArrayList<>();
        for (BlockPos p : positions) {
            BlockSnapshot snapshot = backups.get(p)
                .forgeSnapshot(world, p);
            snapshots.add(snapshot);
            if (MinecraftForge.EVENT_BUS.post(new BlockEvent.PlaceEvent(snapshot, backups.get(p).block, player))) {
                throw new UpgradeException(UpgradeFailure.PERMISSION);
            }
        }
        if (snapshots.size() > 1 && MinecraftForge.EVENT_BUS
            .post(new BlockEvent.MultiPlaceEvent(snapshots, backups.get(positions.get(0)).block, player))) {
            throw new UpgradeException(UpgradeFailure.PERMISSION);
        }
        for (BlockPos p : positions) {
            DetectionResult actual = detector.detect(world, p.x, p.y, p.z);
            if (actual.getSource() == null || !actual.getSource()
                .getKey()
                .equals(
                    plan.detection.getCandidates()
                        .get(0)
                        .getKey()))
                throw new UpgradeException(UpgradeFailure.CHANGED);
        }
    }

    @Override
    public boolean restore(BlockPos p) {
        // A failed precondition may precede any mutation at this position. Leave external changes intact.
        if (!changedByUs.contains(p)) return true;
        Backup backup = backups.get(p);
        try {
            if (!world.blockExists(p.x, p.y, p.z)) throw new IllegalStateException("Rollback chunk was unloaded");
            // Do not invoke a failed machine's breakBlock with a live inventory.
            world.removeTileEntity(p.x, p.y, p.z);
            world.setBlock(p.x, p.y, p.z, backup.block, backup.meta, 3);
            world.removeTileEntity(p.x, p.y, p.z);
            if (backup.nbt != null) {
                TileEntity tile = backup.block.createTileEntity(world, backup.meta);
                if (tile == null) throw new IllegalStateException("Missing rollback tile");
                tile.setWorldObj(world);
                tile.readFromNBT((NBTTagCompound) backup.nbt.copy());
                world.setTileEntity(p.x, p.y, p.z, tile);
                tile.markDirty();
            }
            if (!backup.matches(world, p)) throw new IllegalStateException("Rollback verification failed");
            return true;
        } catch (RuntimeException e) {
            FactoryAutomation.LOG
                .error("Upgrade rollback failed at {} in dimension {}", p, world.provider.dimensionId, e);
            return false;
        }
    }

    @Override
    public void recycle(int count) {
        ItemStack old = plan.source.copy();
        old.stackSize = count;
        give(old);
    }

    private void give(ItemStack stack) {
        while (stack.stackSize > 0) {
            int amount = Math.min(stack.getMaxStackSize(), stack.stackSize);
            ItemStack part = stack.copy();
            part.stackSize = amount;
            player.inventory.addItemStackToInventory(part);
            if (part.stackSize > 0) player.dropPlayerItemWithRandomChoice(part, false);
            stack.stackSize -= amount;
        }
        player.inventory.markDirty();
        player.inventoryContainer.detectAndSendChanges();
    }

    void finishNotifications() {
        world.captureBlockSnapshots = false;
        // Include snapshots recorded by callbacks so their client/neighbor updates are not silently discarded.
        List<BlockSnapshot> captured = new ArrayList<>(world.capturedBlockSnapshots);
        world.capturedBlockSnapshots.clear();
        for (BlockSnapshot snapshot : captured) {
            if (!world.blockExists(snapshot.x, snapshot.y, snapshot.z)) continue;
            world.markAndNotifyBlock(
                snapshot.x,
                snapshot.y,
                snapshot.z,
                null,
                snapshot.getReplacedBlock(),
                world.getBlock(snapshot.x, snapshot.y, snapshot.z),
                3);
        }
        for (Map.Entry<BlockPos, Backup> entry : backups.entrySet()) {
            BlockPos p = entry.getKey();
            if (!changedByUs.contains(p) || !world.blockExists(p.x, p.y, p.z)) continue;
            world.markAndNotifyBlock(p.x, p.y, p.z, null, entry.getValue().block, world.getBlock(p.x, p.y, p.z), 3);
            GregTechAPI.causeMachineUpdate(world, p.x, p.y, p.z);
        }
    }

    private static final class Backup {

        final Block block;
        final int meta;
        final NBTTagCompound nbt;

        Backup(World world, BlockPos p) {
            block = world.getBlock(p.x, p.y, p.z);
            meta = world.getBlockMetadata(p.x, p.y, p.z);
            TileEntity tile = world.getTileEntity(p.x, p.y, p.z);
            nbt = tile == null ? null : MachineStateAdapter.save(tile);
        }

        boolean matches(World world, BlockPos p) {
            if (!world.blockExists(p.x, p.y, p.z) || world.getBlock(p.x, p.y, p.z) != block
                || world.getBlockMetadata(p.x, p.y, p.z) != meta) return false;
            TileEntity tile = world.getTileEntity(p.x, p.y, p.z);
            return nbt == null ? tile == null : tile != null && nbt.equals(MachineStateAdapter.save(tile));
        }

        BlockSnapshot forgeSnapshot(World world, BlockPos p) {
            return new BlockSnapshot(
                world,
                p.x,
                p.y,
                p.z,
                block,
                meta,
                nbt == null ? null : (NBTTagCompound) nbt.copy());
        }
    }
}
