package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.block.BlockChest;
import net.minecraft.block.BlockDirectional;
import net.minecraft.block.BlockFurnace;
import net.minecraft.block.BlockHopper;
import net.minecraft.block.BlockStairs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityDispenser;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.tileentity.TileEntityHopper;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.config.SecurityPermissions;
import appeng.api.implementations.tiles.ISegmentedInventory;
import appeng.me.GridAccessException;
import appeng.me.helpers.IGridProxyable;
import appeng.parts.AEBasePart;
import appeng.tile.AEBaseTile;
import appeng.tile.networking.TileCableBus;
import appeng.util.SettingsFrom;
import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.ae.wireless.TileNetworkAccessPoint;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessBus;
import dev.gtnh.factoryautomation.ae.wireless.WirelessBinding;
import dev.gtnh.factoryautomation.ae.wireless.WirelessNetworkData;
import dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.interfaces.IConfigurationCircuitSupport;
import gregtech.api.interfaces.IDataCopyable;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.common.blocks.BlockLaser;
import gregtech.common.tileentities.render.RenderingTileEntityLaser;

/** Explicit configuration adapters. Full tile saves are used only by the transaction's local undo journal. */
public final class BlueprintState {

    private static final String[] GT_CONFIG = { "mFacing", "mColor", "mWorks", "mInputDisabled", "mOutputDisabled",
        "mStrongRedstone", "mMainFacing", "mFluidTransfer", "mItemTransfer", "mAllowInputFromOutputSide",
        "mDisableFilter", "mDisableMultiStack", "texturePage", "textureIndex", "amperes", "eRotation", "eFlip",
        "machineMode", "batchMode", "inputSeparation", "voidingMode", "alwaysMaxParallel", "powerPanelMaxParallel",
        "mLockedToSingleRecipe", "mSingleRecipeCheck", "mRecipeLocked", "lockedFluidName", "mMode",
        "makePowerfailEvents" };
    private static final String[] AE_GROUPS = { "upgrades", "patterns", "storage", "cells", "input", "output" };

    private BlueprintState() {}

    public static NBTTagCompound full(TileEntity tile) {
        NBTTagCompound tag = new NBTTagCompound();
        tile.writeToNBT(tag);
        return tag;
    }

    public static BlueprintData.Cell capture(World world, BlockPos position, BlockPos origin, EntityPlayer player) {
        try {
            return captureChecked(world, position, origin, player);
        } catch (BlueprintFailure failure) {
            throw failure.at(world, position);
        }
    }

    private static BlueprintData.Cell captureChecked(World world, BlockPos position, BlockPos origin,
        EntityPlayer player) {
        if (position.y < 0 || position.y >= world.getHeight() || !world.blockExists(position.x, position.y, position.z))
            throw error("unloaded", position);
        Block block = world.getBlock(position.x, position.y, position.z);
        int meta = world.getBlockMetadata(position.x, position.y, position.z);
        TileEntity tile = world.getTileEntity(position.x, position.y, position.z);
        if (tile instanceof IGridProxyable grid) verifyAePermission(grid, player, position);
        if (tile instanceof TileCableBus bus) for (ForgeDirection side : ForgeDirection.values()) {
            if (bus.getCableBus()
                .getPart(side) instanceof IGridProxyable grid) verifyAePermission(grid, player, position);
        }
        BlockPos relative = new BlockPos(position.x - origin.x, position.y - origin.y, position.z - origin.z);
        if (block == Blocks.air)
            return new BlueprintData.Cell(relative, "minecraft:air", 0, null, new NBTTagCompound());
        NBTTagCompound settings = new NBTTagCompound();
        ItemStack material;
        if (tile instanceof BaseMetaTileEntity base) {
            IMetaTileEntity machine = base.getMetaTileEntity();
            if (machine == null) throw BlueprintFailure.unsupported("machine");
            if (base.privateAccess() && !player.getUniqueID()
                .equals(base.getOwnerUuid())) throw error("permission", position);
            material = new ItemStack(GregTechAPI.sBlockMachines, 1, base.getMetaTileID());
            NBTTagCompound saved = full(base);
            settings.setString("adapter", "gt");
            settings.setInteger("machine", base.getMetaTileID());
            NBTTagCompound config = new NBTTagCompound();
            copy(saved, config, GT_CONFIG);
            BlueprintTecTech.capture(machine, saved, config);
            settings.setTag("config", config);
            if (machine instanceof IDataCopyable copyable) {
                NBTTagCompound copied = copyable.getCopiedData(player);
                if (copied != null) settings.setTag("copied", copied.copy());
            }
            if (machine instanceof IConfigurationCircuitSupport circuit && circuit.allowSelectCircuit()) {
                settings.setInteger("circuitSlot", circuit.getCircuitSlot());
                ItemStack ghost = machine.getStackInSlot(circuit.getCircuitSlot());
                if (ghost != null) settings.setTag("ghostCircuit", ghost.writeToNBT(new NBTTagCompound()));
            }
            if (saved.hasKey(GTValues.NBT.COVERS)) settings.setTag(
                "covers",
                saved.getTag(GTValues.NBT.COVERS)
                    .copy());
            NBTTagList coverItems = new NBTTagList();
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                ItemStack cover = base.getCoverItemAtSide(side);
                if (cover != null) {
                    NBTTagCompound entry = cover.writeToNBT(new NBTTagCompound());
                    entry.setInteger("side", side.ordinal());
                    coverItems.appendTag(entry);
                }
            }
            settings.setTag("coverItems", coverItems);
        } else {
            if (tile instanceof TileCableBus bus && !(tile instanceof TileWirelessBus)) {
                NBTTagCompound parts = BlueprintParts.capture(bus);
                return new BlueprintData.Cell(
                    relative,
                    Block.blockRegistry.getNameForObject(block),
                    meta,
                    BlueprintParts.representative(parts),
                    parts);
            }
            Item item = Item.getItemFromBlock(block);
            if (!(item instanceof ItemBlock)) throw BlueprintFailure.unsupported("item");
            material = new ItemStack(item, 1, block.getDamageValue(world, position.x, position.y, position.z));
            if (block instanceof BlockLaser && tile instanceof RenderingTileEntityLaser laser) {
                settings.setString("adapter", "laserPlate");
                // This is the player's rendering preference. Beam visibility, color and alignment belong to the
                // machine.
                settings.setBoolean("realism", laser.realism);
            } else if (BlueprintStructureTiles.supports(block, meta, tile)) {
                BlueprintStructureTiles.capture(block, meta, tile, settings, player);
            } else if (tile instanceof TileNetworkAccessPoint point) {
                settings.setString("adapter", "accessPoint");
                settings.setInteger(
                    "color",
                    point.getColor()
                        .ordinal());
                NBTTagCompound saved = full(point);
                copy(saved, settings, "network", "world");
            } else if (tile instanceof AEBaseTile ae) {
                if (ae instanceof TileCableBus && !(ae instanceof TileWirelessBus))
                    throw BlueprintFailure.unsupported("part");
                settings.setString("adapter", "ae");
                settings.setInteger(
                    "forward",
                    ae.getForward()
                        .ordinal());
                settings.setInteger(
                    "up",
                    ae.getUp()
                        .ordinal());
                NBTTagCompound copied = ae instanceof TileWirelessBus bus && bus.part() != null ? bus.part()
                    .downloadSettings(SettingsFrom.MEMORY_CARD) : ae.downloadSettings(SettingsFrom.MEMORY_CARD);
                if (copied != null) settings.setTag("copied", copied.copy());
                if (ae instanceof TileWirelessBus bus && bus.part() != null) settings.setInteger(
                    "partSide",
                    bus.part()
                        .getSide()
                        .ordinal());
            } else if (tile instanceof TileEntityChest || tile instanceof TileEntityHopper
                || tile instanceof TileEntityDispenser
                || tile instanceof TileEntityFurnace
                || tile instanceof TileEntitySign) {
                    settings.setString("adapter", "vanilla");
                    NBTTagCompound config = new NBTTagCompound();
                    copy(full(tile), config, "CustomName", "Text1", "Text2", "Text3", "Text4");
                    settings.setTag("config", config);
                } else if (tile != null) throw BlueprintFailure.unsupported("tile");
        }
        if (tile != null) settings.setTag("inventories", inventories(tile));
        WirelessBinding binding = WirelessRuntime.binding(tile);
        var vacuum = dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding.of(tile);
        if (vacuum != null) vacuum.save(settings);
        if (binding != null && binding.network() != null) {
            settings.setString(
                "network",
                binding.network()
                    .toString());
            settings.setString(
                "world",
                binding.world()
                    .toString());
        }
        return new BlueprintData.Cell(relative, Block.blockRegistry.getNameForObject(block), meta, material, settings);
    }

    public static IllegalArgumentException error(String reason, BlockPos position) {
        return new IllegalArgumentException("factoryautomation.blueprint." + reason + "|" + position);
    }

    private static void verifyAePermission(IGridProxyable grid, EntityPlayer player, BlockPos position) {
        if (grid.getProxy() == null || grid.getProxy()
            .getNode() == null) return;
        try {
            if (!grid.getProxy()
                .getSecurity()
                .hasPermission(player, SecurityPermissions.BUILD)) throw error("permission", position);
        } catch (GridAccessException failure) {
            throw error("permission", position);
        }
    }

    public static void verifyBinding(NBTTagCompound settings, EntityPlayer player) {
        if (settings.hasKey(dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding.TAG)) {
            var saved = settings.getCompoundTag(dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding.TAG);
            var data = dev.gtnh.factoryautomation.vacuum.VacuumNetworkData.get();
            if (!data.worldId()
                .toString()
                .equals(saved.getString("world"))
                || data.directory()
                    .resolve(NetworkDirectory.parseId(saved.getString("network"))) == null)
                throw new IllegalArgumentException("factoryautomation.blueprint.network");
        }
        if (!settings.hasKey("network")) return;
        WirelessNetworkData data = WirelessNetworkData.get();
        UUID id = NetworkDirectory.parseId(settings.getString("network"));
        NetworkDirectory.Entry entry = data.directory()
            .get(
                data.directory()
                    .resolve(id));
        if (!data.worldId()
            .toString()
            .equals(settings.getString("world")) || entry == null || !WirelessRuntime.visible(entry, player))
            throw new IllegalArgumentException("factoryautomation.blueprint.network");
    }

    public static Map<String, IInventory> groups(TileEntity tile) {
        Object host = tile instanceof TileWirelessBus bus ? bus.part() : tile;
        return groupsFor(host);
    }

    public static Map<String, IInventory> groupsFor(Object host) {
        Map<String, IInventory> groups = new LinkedHashMap<>();
        IInventory rack = BlueprintTecTech.rackInventory(host);
        if (rack != null) {
            groups.put("main", rack);
            return groups;
        }
        Set<IInventory> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        if (host instanceof ISegmentedInventory || host instanceof AEBasePart) {
            for (String name : AE_GROUPS) {
                IInventory inv = host instanceof ISegmentedInventory segmented ? segmented.getInventoryByName(name)
                    : ((AEBasePart) host).getInventoryByName(name);
                if (inv != null && seen.add(inv)) groups.put(name, inv);
            }
        }
        if (host instanceof IInventory inv && seen.add(inv) && !(host instanceof ISegmentedInventory))
            groups.put("main", inv);
        return groups;
    }

    private static boolean realSlot(TileEntity tile, int index) {
        if (!(tile instanceof BaseMetaTileEntity base)) return true;
        if (base.getMetaTileEntity() instanceof IConfigurationCircuitSupport circuit && circuit.allowSelectCircuit()
            && index == circuit.getCircuitSlot()) return false;
        return base.getMetaTileEntity()
            .isValidSlot(index);
    }

    public static NBTTagList inventories(TileEntity tile) {
        return inventoriesFor(tile instanceof TileWirelessBus bus ? bus.part() : tile);
    }

    public static NBTTagList inventoriesFor(Object host) {
        NBTTagList list = new NBTTagList();
        for (Map.Entry<String, IInventory> group : groupsFor(host).entrySet()) {
            IInventory inventory = group.getValue();
            if (inventory.getSizeInventory() > 1024)
                throw BlueprintFailure.unsupported("inventory", group.getKey(), inventory.getSizeInventory(), 1024)
                    .subject(null, host);
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("name", group.getKey());
            NBTTagList slots = new NBTTagList();
            for (int i = 0; i < inventory.getSizeInventory(); i++) {
                if (host instanceof TileEntity tile && !realSlot(tile, i)) continue;
                ItemStack stack = inventory.getStackInSlot(i);
                NBTTagCompound slot = new NBTTagCompound();
                slot.setInteger("slot", i);
                if (stack != null && stack.stackSize > 0) slot.setTag("item", writeItem(stack));
                slots.appendTag(slot);
            }
            tag.setTag("slots", slots);
            list.appendTag(tag);
        }
        return list;
    }

    public static List<ItemStack> contents(NBTTagCompound settings) {
        List<ItemStack> contents = new ArrayList<>();
        NBTTagList parts = settings.getTagList("parts", 10);
        for (int i = 0; i < parts.tagCount(); i++) {
            NBTTagCompound part = parts.getCompoundTagAt(i);
            contents.add(readItem(part.getCompoundTag("material")));
            contents.addAll(contents(part.getCompoundTag("settings")));
        }
        NBTTagList facades = settings.getTagList("facades", 10);
        for (int i = 0; i < facades.tagCount(); i++) contents.add(readItem(facades.getCompoundTagAt(i)));
        NBTTagList groups = settings.getTagList("inventories", 10);
        for (int i = 0; i < groups.tagCount(); i++) {
            NBTTagList slots = groups.getCompoundTagAt(i)
                .getTagList("slots", 10);
            for (int j = 0; j < slots.tagCount(); j++) {
                ItemStack item = item(slots.getCompoundTagAt(j));
                if (item != null) contents.add(item);
            }
        }
        NBTTagList covers = settings.getTagList("coverItems", 10);
        for (int i = 0; i < covers.tagCount(); i++) {
            ItemStack cover = ItemStack.loadItemStackFromNBT(covers.getCompoundTagAt(i));
            if (cover != null) contents.add(cover);
        }
        return contents;
    }

    public static ItemStack item(NBTTagCompound slot) {
        return slot.hasKey("item") ? readItem(slot.getCompoundTag("item")) : null;
    }

    public static NBTTagCompound writeItem(ItemStack item) {
        // Air selections and removals have no material item, but still need a stable row/group key.
        if (item == null) return new NBTTagCompound();
        NBTTagCompound tag = BlueprintItems.canonical(item)
            .writeToNBT(new NBTTagCompound());
        tag.setInteger("blueprintCount", item.stackSize);
        return tag;
    }

    public static ItemStack readItem(NBTTagCompound tag) {
        ItemStack item = ItemStack.loadItemStackFromNBT(tag);
        if (item != null && tag.hasKey("blueprintCount")) item.stackSize = tag.getInteger("blueprintCount");
        if (item != null && item.stackSize <= 0)
            throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
        return item;
    }

    public static BlueprintData.Cell rotated(BlueprintData.Cell source, int turns) {
        Block block = (Block) Block.blockRegistry.getObject(source.block);
        int meta = source.meta;
        if (block instanceof BlockChest || block instanceof BlockFurnace || block instanceof BlockHopper)
            meta = (meta & 8) | BlueprintGeometry.facing(meta & 7, turns);
        else if (block instanceof BlockStairs) {
            int[] directions = { 5, 4, 3, 2 };
            int side = BlueprintGeometry.facing(directions[meta & 3], turns);
            for (int i = 0; i < directions.length; i++) if (directions[i] == side) meta = (meta & 4) | i;
        } else if (block instanceof BlockDirectional) meta = (meta & ~3) | Math.floorMod((meta & 3) + turns, 4);
        NBTTagCompound settings = (NBTTagCompound) source.settings.copy();
        if (BlueprintParts.isMultipart(settings)) settings = BlueprintParts.rotate(settings, turns);
        NBTTagList covers = settings.getTagList("coverItems", 10);
        for (int i = 0; i < covers.tagCount(); i++) {
            NBTTagCompound cover = covers.getCompoundTagAt(i);
            cover.setInteger("side", BlueprintGeometry.facing(cover.getInteger("side"), turns));
        }
        return new BlueprintData.Cell(source.relative, source.block, meta, source.material, settings);
    }

    public static boolean matches(ItemStack first, ItemStack second) {
        return first != null && second != null
            && first.isItemEqual(second)
            && (ItemStack.areItemStackTagsEqual(first, second)
                || ItemStack.areItemStackTagsEqual(BlueprintItems.canonical(first), BlueprintItems.canonical(second)));
    }

    public static boolean same(BlueprintData.Cell expected, BlueprintData.Cell actual) {
        return expected.block.equals(actual.block) && expected.meta == actual.meta
            && expected.settings.getInteger("machine") == actual.settings.getInteger("machine");
    }

    public static void apply(TileEntity tile, NBTTagCompound settings, EntityPlayer player, int turns) {
        if (tile == null) {
            if (!settings.hasNoTags()) throw new IllegalArgumentException("factoryautomation.blueprint.placement");
            return;
        }
        if (tile instanceof TileCableBus bus && BlueprintParts.isMultipart(settings)) {
            BlueprintParts.restoreLayout(bus, settings, player);
            return;
        }
        if ("laserPlate".equals(settings.getString("adapter"))) {
            if (!(tile instanceof RenderingTileEntityLaser laser) || !(tile.getBlockType() instanceof BlockLaser))
                throw new IllegalArgumentException("factoryautomation.blueprint.placement");
            laser.realism = settings.getBoolean("realism");
        } else if (BlueprintStructureTiles.supports(tile.getBlockType(), tile.getBlockMetadata(), tile)) {
            BlueprintStructureTiles.apply(tile, settings, player);
        } else if (tile instanceof TileNetworkAccessPoint point) {
            point.restoreBlueprint(
                NetworkDirectory.parseId(settings.getString("network")),
                settings.getInteger("color"),
                player);
        } else if (tile instanceof BaseMetaTileEntity base) {
            NBTTagCompound state = full(base);
            NBTTagCompound config = (NBTTagCompound) settings.getCompoundTag("config")
                .copy();
            rotateFacing(config, "mFacing", turns);
            rotateFacing(config, "mMainFacing", turns);
            merge(config, state);
            NBTTagList covers = (NBTTagList) settings.getTagList("covers", 10)
                .copy();
            for (int i = 0; i < covers.tagCount(); i++) {
                NBTTagCompound cover = covers.getCompoundTagAt(i);
                cover.setByte("s", (byte) BlueprintGeometry.facing(cover.getByte("s"), turns));
            }
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                if (base.hasCoverAtSide(side)) base.detachCover(side);
            }
            state.setTag(GTValues.NBT.COVERS, covers);
            // GT replaces the MetaTileEntity when reading NBT. Retire its old AE node before detaching it.
            if (base.getProxy() != null) base.getProxy()
                .invalidate();
            base.getMetaTileEntity()
                .onRemoval();
            base.readFromNBT(state);
            // Native ME hatches stop ticking while idle. The replacement needs first ticks for registration and UI.
            base.enableTicking();
            if (base.getMetaTileEntity() instanceof gregtech.api.metatileentity.MetaTileEntity machine
                && machine.getProxy() != null)
                machine.getProxy()
                    .setOwner(player);
            if (settings.hasKey("circuitSlot")) base.setInventorySlotContents(
                settings.getInteger("circuitSlot"),
                settings.hasKey("ghostCircuit")
                    ? ItemStack.loadItemStackFromNBT(settings.getCompoundTag("ghostCircuit"))
                    : null);
            if (settings.hasKey("copied") && base.getMetaTileEntity() instanceof IDataCopyable copyable
                && !copyable.pasteCopiedData(
                    player,
                    (NBTTagCompound) settings.getCompoundTag("copied")
                        .copy()))
                throw new IllegalArgumentException("factoryautomation.blueprint.placement");
        } else if (tile instanceof AEBaseTile ae) {
            if (ae instanceof IGridProxyable grid) grid.getProxy()
                .setOwner(player);
            ae.setOrientation(
                ForgeDirection.getOrientation(BlueprintGeometry.facing(settings.getInteger("forward"), turns)),
                ForgeDirection.getOrientation(BlueprintGeometry.facing(settings.getInteger("up"), turns)));
            if (ae instanceof TileWirelessBus bus) {
                if (bus.part() == null || !bus.face(
                    ForgeDirection.getOrientation(BlueprintGeometry.facing(settings.getInteger("partSide"), turns))))
                    throw new IllegalArgumentException("factoryautomation.blueprint.placement");
                bus.part()
                    .uploadSettings(SettingsFrom.MEMORY_CARD, settings.getCompoundTag("copied"));
            } else ae.uploadSettings(SettingsFrom.MEMORY_CARD, settings.getCompoundTag("copied"));
        } else {
            NBTTagCompound state = full(tile);
            merge(settings.getCompoundTag("config"), state);
            tile.readFromNBT(state);
        }
        WirelessBinding binding = WirelessRuntime.binding(tile);
        if (binding != null) binding.bind(NetworkDirectory.parseId(settings.getString("network")), player);
        var vacuum = dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding.of(tile);
        if (vacuum != null) vacuum.bind(
            NetworkDirectory.parseId(
                settings.getCompoundTag(dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding.TAG)
                    .getString("network")),
            player);
        tile.markDirty();
    }

    public static boolean restored(BlueprintData.Cell expected, BlueprintData.Cell actual) {
        if (!same(expected, actual)) return false;
        if (!BlueprintStructureTiles.restored(expected.settings, actual.settings)) return false;
        if (!BlueprintTecTech.restored(expected.settings, actual.settings)) return false;
        if ("laserPlate".equals(expected.settings.getString("adapter"))
            && (!"laserPlate".equals(actual.settings.getString("adapter"))
                || expected.settings.getBoolean("realism") != actual.settings.getBoolean("realism")))
            return false;
        if (!BlueprintInputMirror.restored(expected.settings, actual.settings)) return false;
        if (BlueprintParts.isMultipart(expected.settings))
            return BlueprintParts.parts(physicalInventories(expected.settings))
                .equals(BlueprintParts.parts(physicalInventories(actual.settings)))
                && BlueprintParts.facades(expected.settings)
                    .equals(BlueprintParts.facades(actual.settings));
        return physicalInventories(expected.settings).getTagList("inventories", 10)
            .equals(physicalInventories(actual.settings).getTagList("inventories", 10));
    }

    // Empty slot counts depend on installed capacity cards; verify every physical item, ignoring only empty slots.
    private static NBTTagCompound physicalInventories(NBTTagCompound settings) {
        NBTTagCompound result = (NBTTagCompound) settings.copy();
        NBTTagList groups = result.getTagList("inventories", 10);
        for (int i = groups.tagCount() - 1; i >= 0; i--) {
            NBTTagList slots = groups.getCompoundTagAt(i)
                .getTagList("slots", 10);
            for (int j = slots.tagCount() - 1; j >= 0; j--) {
                NBTTagCompound slot = slots.getCompoundTagAt(j);
                ItemStack stack = item(slot);
                if (stack == null) slots.removeTag(j);
                else slot.setTag("item", writeItem(stack));
            }
            if (slots.tagCount() == 0) groups.removeTag(i);
        }
        // NBTTagList retains its element type after the last group is removed. An absent inventory in an NEI
        // layout and a freshly placed machine's empty inventory represent the same physical state.
        if (groups.tagCount() == 0) result.removeTag("inventories");
        NBTTagList parts = result.getTagList("parts", 10);
        for (int i = 0; i < parts.tagCount(); i++) {
            NBTTagCompound part = parts.getCompoundTagAt(i);
            part.setTag("settings", physicalInventories(part.getCompoundTag("settings")));
        }
        return result;
    }

    public static void clearContents(TileEntity tile) {
        if (tile == null) return;
        if (tile instanceof TileCableBus bus && !(tile instanceof TileWirelessBus)) {
            for (ForgeDirection side : ForgeDirection.values()) clearContentsFor(
                bus.getCableBus()
                    .getPart(side));
        } else clearContentsFor(tile instanceof TileWirelessBus bus ? bus.part() : tile);
    }

    private static void clearContentsFor(Object host) {
        // Empty patterns/storage before removing upgrades so capacity changes cannot drop already-accounted items.
        List<String> names = new ArrayList<>(groupsFor(host).keySet());
        java.util.Collections.reverse(names);
        for (String name : names) {
            IInventory inventory = groupsFor(host).get(name);
            if (inventory == null) continue;
            for (int i = 0; i < inventory.getSizeInventory(); i++)
                if (!(host instanceof TileEntity tile) || realSlot(tile, i))
                    inventory.setInventorySlotContents(i, null);
            inventory.markDirty();
        }
    }

    public static void restoreContents(TileEntity tile, NBTTagCompound settings) {
        if (tile == null) return;
        restoreContentsFor(tile instanceof TileWirelessBus bus ? bus.part() : tile, settings);
    }

    public static void restoreContentsFor(Object host, NBTTagCompound settings) {
        NBTTagList groups = settings.getTagList("inventories", 10);
        for (int i = 0; i < groups.tagCount(); i++) {
            NBTTagCompound group = groups.getCompoundTagAt(i);
            IInventory inventory = groupsFor(host).get(group.getString("name"));
            if (inventory == null) throw new IllegalArgumentException("factoryautomation.blueprint.placement");
            NBTTagList slots = group.getTagList("slots", 10);
            for (int j = 0; j < slots.tagCount(); j++) {
                NBTTagCompound slot = slots.getCompoundTagAt(j);
                int index = slot.getInteger("slot");
                if (index >= inventory.getSizeInventory() && BlueprintPlacement.partial()) {
                    slots.removeTag(j--);
                    continue;
                }
                if (index < 0 || index >= inventory.getSizeInventory())
                    throw new IllegalArgumentException("factoryautomation.blueprint.placement");
                ItemStack item = item(slot);
                inventory.setInventorySlotContents(index, ItemStack.copyItemStack(item));
                ItemStack actual = inventory.getStackInSlot(index);
                // Native ME slot callbacks inspect storage cells and add empty bookkeeping NBT. Use the same
                // physical-item identity as payment/capture, while requiring the exact supplied count.
                if (item == null ? actual != null
                    : actual == null || item.stackSize != actual.stackSize || !matches(item, actual))
                    throw new IllegalArgumentException("factoryautomation.blueprint.placement");
            }
            inventory.markDirty();
        }
    }

    public static void applyAeSettings(TileEntity tile, NBTTagCompound settings) {
        if (tile instanceof TileWirelessBus bus && bus.part() != null) bus.part()
            .uploadSettings(SettingsFrom.MEMORY_CARD, settings.getCompoundTag("copied"));
        else if (tile instanceof AEBaseTile ae)
            ae.uploadSettings(SettingsFrom.MEMORY_CARD, settings.getCompoundTag("copied"));
    }

    private static void rotateFacing(NBTTagCompound tag, String key, int turns) {
        if (tag.hasKey(key)) tag.setByte(key, (byte) BlueprintGeometry.facing(tag.getByte(key), turns));
    }

    public static void merge(NBTTagCompound source, NBTTagCompound target) {
        for (Object key : source.func_150296_c()) target.setTag(
            (String) key,
            source.getTag((String) key)
                .copy());
    }

    private static void copy(NBTTagCompound source, NBTTagCompound target, String... keys) {
        for (String key : keys) if (source.hasKey(key)) target.setTag(
            key,
            source.getTag(key)
                .copy());
    }
}
