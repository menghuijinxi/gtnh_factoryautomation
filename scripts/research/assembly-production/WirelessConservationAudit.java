package dev.gtnh.assemblyprobe;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.AEApi;
import appeng.api.definitions.IBlockDefinition;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.parts.automation.PartSharedItemBus;
import appeng.tile.storage.TileDrive;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import com.glodblock.github.common.tile.TileCertusQuartzTank;
import com.glodblock.github.loader.ItemAndBlockHolder;
import dev.gtnh.factoryautomation.ae.wireless.TileNetworkAccessPoint;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessBus;
import dev.gtnh.factoryautomation.ae.wireless.WirelessAEType;
import dev.gtnh.factoryautomation.ae.wireless.WirelessBinding;
import dev.gtnh.factoryautomation.ae.wireless.WirelessContent;
import dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputBusME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputME;

/** Conservation checks around native AE/GT transfers, including real dimension save/unload/reload. */
public final class WirelessConservationAudit {
    private static final int X = 1280, Y = 90, Z = 1280;
    private static final int[] DIMS = {0, -1, 7};
    private static final int[] ITEM_BATCH = {1, 63, 64, 65, 127, 257, 1601};
    private static final int[] FLUID_BATCH = {1, 999, 1000, 1001, 31999, 32000, 128001};
    private static final int[] ITEM_DRAIN = {1, 7, 31, 64};
    private static final int[] FLUID_DRAIN = {1, 999, 1000, 1001, 4095, 8191};
    private final Consumer<String> log;
    private final TileNetworkAccessPoint[] points = new TileNetworkAccessPoint[3];
    private final TileDrive[] drives = new TileDrive[3];
    private final UUID[] networks = new UUID[3];
    private final List<ForgeChunkManager.Ticket> tickets = new ArrayList<>();
    private final List<Lane> lanes = new ArrayList<>();
    private Object mod;
    private int phase, ticks, started, offlineSince, cuts, checks;
    private long simulated, partialItems, partialFluids, fullChests, fullTanks;
    private boolean offlineItemBuffered, offlineFluidBuffered;

    private static final class Lane {
        final int id, source, feedDim, sinkDim, x;
        final ItemStack item;
        final FluidStack fluid;
        final long initialItems, initialFluid;
        long unsubmittedItems, unsubmittedFluid, deliveredItems, deliveredFluid;
        int previousItems, previousFluid;
        BaseMetaTileEntity itemFeed, fluidFeed;
        TileWirelessBus itemExport, fluidExport;
        TileEntityChest chest;
        TileCertusQuartzTank tank;

        Lane(int id) {
            this.id = id; source = id % 3; feedDim = (source + 1) % 3; sinkDim = (source + 2) % 3;
            x = X + 8 + id * 3;
            NBTTagCompound tag = new NBTTagCompound(); tag.setInteger("wirelessAuditLane", id);
            item = new ItemStack(Items.diamond); item.setTagCompound((NBTTagCompound) tag.copy());
            // This AE version's AEFluidStack(FluidStack) ignores fluid NBT, including on wired networks.
            // Use real, distinct registered fluids rather than a tag the native stack cannot represent.
            fluid = switch (id) {
                case 0 -> new FluidStack(FluidRegistry.WATER, 1);
                case 1 -> new FluidStack(FluidRegistry.LAVA, 1);
                case 2 -> Materials.Oxygen.getGas(1);
                case 3 -> Materials.Hydrogen.getGas(1);
                case 4 -> Materials.Nitrogen.getGas(1);
                case 5 -> Materials.Helium.getGas(1);
                case 6 -> Materials.Argon.getGas(1);
                case 7 -> Materials.Chlorine.getGas(1);
                case 8 -> Materials.Fluorine.getGas(1);
                case 9 -> Materials.Steam.getGas(1);
                case 10 -> Materials.Methane.getGas(1);
                default -> Materials.CarbonDioxide.getGas(1);
            };
            require(fluid != null, "Native GT fluid registered");
            initialItems = unsubmittedItems = 4003 + id * 13;
            initialFluid = unsubmittedFluid = 1000003 + id * 997;
        }
        MTEHatchOutputBusME itemBus() { return (MTEHatchOutputBusME) itemFeed.getMetaTileEntity(); }
        MTEHatchOutputME fluidHatch() { return (MTEHatchOutputME) fluidFeed.getMetaTileEntity(); }
    }

    public WirelessConservationAudit(Consumer<String> log) { this.log = log; }

    public void initialize(Object mod) {
        this.mod = mod;
        ForgeChunkManager.setForcedChunkLoadingCallback(mod, (List<ForgeChunkManager.Ticket> old, net.minecraft.world.World world) -> {
            for (ForgeChunkManager.Ticket ticket : old) ForgeChunkManager.releaseTicket(ticket);
        });
    }

    public boolean tick(WorldServer home) throws Exception {
        if (++ticks > 12000) throw new AssertionError("Conservation audit timed out: " + progress());
        if (phase == 0) {
            NBTTagCompound marker = new NBTTagCompound(); marker.setInteger("wirelessAuditLane", 999);
            require(AEFluidStack.create(new FluidStack(FluidRegistry.WATER, 1, marker)).getFluidStack().tag == null, "Preflight confirms native AE fluid NBT limitation without any wireless network");
            log.accept("Preflight: native AEFluidStack conversion drops custom fluid NBT before wireless code runs; item lanes use NBT, fluid lanes use 12 distinct real registered fluids.");
            for (int d = 0; d < 3; d++) { keep(world(d)); source(d); }
            for (int i = 0; i < 12; i++) {
                Lane lane = new Lane(i); lanes.add(lane);
                WorldServer feed = world(lane.feedDim), sink = world(lane.sinkDim);
                lane.itemFeed = gt(feed, lane.x, Z + 8, 31904);
                lane.fluidFeed = gt(feed, lane.x, Z + 12, 31905);
                sink.setBlock(lane.x, Y, Z + 16, Blocks.chest, 0, 3);
                lane.chest = (TileEntityChest) sink.getTileEntity(lane.x, Y, Z + 16);
                // Only one usable slot: native exporters must obey partial acceptance / full inventories.
                for (int slot = 1; slot < lane.chest.getSizeInventory(); slot++) lane.chest.setInventorySlotContents(slot, new ItemStack(Items.stick, 64));
                sink.setBlock(lane.x, Y, Z + 20, ItemAndBlockHolder.CERTUS_QUARTZ_TANK, 0, 3);
                lane.tank = (TileCertusQuartzTank) sink.getTileEntity(lane.x, Y, Z + 20);
                lane.itemExport = device(sink, WirelessAEType.EXPORT_BUS, lane.x + 1, Z + 16);
                lane.fluidExport = device(sink, WirelessAEType.FLUID_EXPORT_BUS, lane.x + 1, Z + 20);
            }
            phase = 1; return false;
        }
        if (phase == 1) {
            for (TileNetworkAccessPoint point : points) if (!"online".equals(point.status())) return false;
            for (int i = 0; i < 3; i++) networks[i] = points[i].network();
            for (Lane lane : lanes) {
                bind(lane.itemFeed, lane.source); bind(lane.fluidFeed, lane.source);
                bind(lane.itemExport, lane.source); bind(lane.fluidExport, lane.source);
                configure(lane.itemExport, AEItemStack.create(lane.item));
                configure(lane.fluidExport, AEFluidStack.create(lane.fluid));
            }
            phase = 2; started = ticks;
            log.accept("Conservation fixture: 12 independent item/fluid lanes (NBT-tagged items, 12 real fluid types), 48 wireless endpoints, 3 physical AE grids in dimensions 0/-1/7; native GT output caches -> native AE cells -> native AE export buses -> real chests/tanks.");
            return false;
        }

        // A retained unloaded tile is read only for accounting. Recover below replaces every reference with disk-loaded tiles.
        if (phase == 3 && DimensionManager.getWorld(-1) == null && ticks - offlineSince >= 45) {
            keep(world(1)); recover(); phase = 4;
            verify();
            log.accept("PASS: native dimension reload " + cuts + " preserves all physical cell/cache/chest/tank counts before transfers resume.");
        }
        if (phase == 4 && online()) phase = 2;
        int age = ticks - started;
        for (Lane lane : lanes) {
            if (WirelessRuntime.loaded(lane.itemFeed)) feed(lane, age);
            if (WirelessRuntime.loaded(lane.chest)) drain(lane, age);
        }
        verify();
        if (phase == 3 && DimensionManager.getWorld(-1) == null) {
            for (Lane lane : lanes) if (lane.source == 1) {
                if (lane.itemBus().getProvider().getCachedAmount() > 0) offlineItemBuffered = true;
                if (lane.fluidHatch().getProvider().getCachedAmount() > 0) offlineFluidBuffered = true;
            }
        }
        if (phase == 2 && cuts < 3 && age >= 160 + cuts * 240 && online()) {
            long remainingItems = 0, remainingFluid = 0, movedItems = 0, movedFluid = 0;
            for (Lane lane : lanes) { remainingItems += lane.initialItems - lane.deliveredItems; remainingFluid += lane.initialFluid - lane.deliveredFluid; movedItems += lane.deliveredItems; movedFluid += lane.deliveredFluid; }
            require(remainingItems > 0 && remainingFluid > 0 && movedItems > 0 && movedFluid > 0, "Unload occurs during partially completed real item AND fluid delivery");
            WorldServer nether = DimensionManager.getWorld(-1);
            for (ForgeChunkManager.Ticket ticket : new ArrayList<>(tickets)) if (ticket.world == nether) { ForgeChunkManager.releaseTicket(ticket); tickets.remove(ticket); }
            DimensionManager.unloadWorld(-1); offlineSince = ticks; phase = 3; cuts++;
            log.accept("Interrupt " + cuts + " during active native transfers: " + progress());
        }
        if (age % 200 == 0) log.accept("Conservation checkpoint: " + progress());
        if (cuts == 3 && phase == 2 && done()) {
            require(offlineItemBuffered && offlineFluidBuffered && partialItems > 0 && partialFluids > 0 && fullChests > 0 && fullTanks > 0 && simulated > 0, "Stress conditions actually occurred");
            log.accept("PASS: " + progress() + "; all unsubmitted stock, native GT caches, AE cells and target inventories empty of test resources. 48 endpoints, 12 NBT-isolated lanes, 3 actual dimension unload/reload cycles during transfer; every lane conserved on every checked server tick.");
            log.accept("Coverage: simulation calls=" + simulated + ", item destination receipt observations below 96=" + partialItems + ", fluid destination receipt observations below 96000=" + partialFluids + ", full chest observations=" + fullChests + ", full tank observations=" + fullTanks + ", source-offline item cache populated=" + offlineItemBuffered + ", source-offline fluid cache populated=" + offlineFluidBuffered + ". Orderly Forge unload/reload tested; forced process termination and arbitrary third-party handlers not tested.");
            for (ForgeChunkManager.Ticket ticket : tickets) ForgeChunkManager.releaseTicket(ticket);
            tickets.clear(); return true;
        }
        return false;
    }

    private void feed(Lane lane, int age) {
        int itemCount = (int) Math.min(lane.unsubmittedItems, ITEM_BATCH[(age + lane.id) % ITEM_BATCH.length]);
        int fluidCount = (int) Math.min(lane.unsubmittedFluid, FLUID_BATCH[(age + lane.id) % FLUID_BATCH.length]);
        if (itemCount > 0) {
            ItemStack input = lane.item.copy(); input.stackSize = itemCount;
            if (age % 11 == 0) { long before = lane.itemBus().getProvider().getCachedAmount(); lane.itemBus().storePartial(input.copy(), true); require(before == lane.itemBus().getProvider().getCachedAmount(), "Item simulation leaves native cache unchanged"); simulated++; }
            lane.itemBus().storePartial(input, false);
            require(input.stackSize >= 0 && input.stackSize <= itemCount, "Native item remainder in range");
            lane.unsubmittedItems -= itemCount - input.stackSize;
        }
        if (fluidCount > 0) {
            FluidStack input = lane.fluid.copy(); input.amount = fluidCount;
            if (age % 11 == 0) { long before = lane.fluidHatch().getProvider().getCachedAmount(); lane.fluidHatch().fill(input.copy(), false); require(before == lane.fluidHatch().getProvider().getCachedAmount(), "Fluid simulation leaves native cache unchanged"); simulated++; }
            int accepted = lane.fluidHatch().fill(input, true);
            require(accepted >= 0 && accepted <= fluidCount, "Native fluid accepted quantity in range");
            lane.unsubmittedFluid -= accepted;
        }
    }

    private void drain(Lane lane, int age) {
        ItemStack slot = lane.chest.getStackInSlot(0);
        int currentItems = slot == null ? 0 : slot.stackSize;
        int currentFluid = lane.tank.tank.getFluidAmount();
        int receivedItems = currentItems - lane.previousItems, receivedFluid = currentFluid - lane.previousFluid;
        if (receivedItems > 0 && receivedItems < 96) partialItems++;
        if (receivedFluid > 0 && receivedFluid < 96000) partialFluids++;
        if (slot != null && slot.stackSize == 64) fullChests++;
        if (lane.tank.tank.getFluidAmount() == lane.tank.tank.getCapacity()) fullTanks++;
        if (age < 100) { lane.previousItems = currentItems; lane.previousFluid = currentFluid; return; }
        if (slot != null && age % 4 != 0) {
            require(AEItemStack.create(lane.item).isSameType(slot), "Destination contains exactly its own NBT item");
            ItemStack removed = lane.chest.decrStackSize(0, ITEM_DRAIN[(age / 4 + lane.id) % ITEM_DRAIN.length]);
            if (removed != null) lane.deliveredItems += removed.stackSize;
            lane.chest.markDirty();
        }
        if (age % 3 == 0) {
            FluidStack removed = lane.tank.drain(ForgeDirection.UP, FLUID_DRAIN[(age / 3 + lane.id) % FLUID_DRAIN.length], true);
            if (removed != null) { require(lane.fluid.isFluidEqual(removed), "Destination contains exactly its own NBT fluid"); lane.deliveredFluid += removed.amount; }
        }
        slot = lane.chest.getStackInSlot(0);
        lane.previousItems = slot == null ? 0 : slot.stackSize;
        lane.previousFluid = lane.tank.tank.getFluidAmount();
    }

    @SuppressWarnings("unchecked")
    private void verify() {
        long[] cellItems = new long[12], cellFluid = new long[12];
        for (int source = 0; source < 3; source++) {
            // Read a COPY of the physical storage cell, bypassing aggregate network monitors and their rebuild caches.
            IMEInventoryHandler<IAEItemStack> itemCell = AEApi.instance().registries().cell().getCellInventory(drives[source].getStackInSlot(0).copy(), null, StorageChannel.ITEMS);
            IMEInventoryHandler<IAEFluidStack> fluidCell = AEApi.instance().registries().cell().getCellInventory(drives[source].getStackInSlot(1).copy(), null, StorageChannel.FLUIDS);
            for (IAEItemStack stack : itemCell.getAvailableItems(appeng.util.item.AEItemStackType.ITEM_STACK_TYPE.createPrimitiveList())) {
                int id = lane(stack.getItemStack().getTagCompound());
                require(lanes.get(id).source == source && AEItemStack.create(lanes.get(id).item).isSameType(stack), "Cell holds only items of its own numbered network and exact NBT"); cellItems[id] += stack.getStackSize();
            }
            for (IAEFluidStack stack : fluidCell.getAvailableItems(appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE.createPrimitiveList())) {
                int id = fluidLane(stack.getFluidStack());
                require(lanes.get(id).source == source && lanes.get(id).fluid.isFluidEqual(stack.getFluidStack()), "Cell holds only fluids of its own numbered network"); cellFluid[id] += stack.getStackSize();
            }
        }
        for (Lane lane : lanes) {
            long itemCache = lane.itemBus().getProvider().getCachedAmount();
            long fluidCache = lane.fluidHatch().getProvider().getCachedAmount();
            require(itemCache == lane.itemBus().getProvider().getCachedAmount(AEItemStack.create(lane.item)), "Item cache preserves exact identity");
            require(fluidCache == lane.fluidHatch().getProvider().getCachedAmount(AEFluidStack.create(lane.fluid)), "Fluid cache preserves exact identity");
            ItemStack slot = lane.chest.getStackInSlot(0);
            if (slot != null) require(AEItemStack.create(lane.item).isSameType(slot), "No wrong item/NBT in destination");
            for (int i = 1; i < lane.chest.getSizeInventory(); i++) require(lane.chest.getStackInSlot(i) != null && lane.chest.getStackInSlot(i).getItem() == Items.stick && lane.chest.getStackInSlot(i).stackSize == 64, "Blocked chest slots unchanged");
            FluidStack tank = lane.tank.tank.getFluid();
            if (tank != null) require(lane.fluid.isFluidEqual(tank), "No wrong fluid/NBT in destination");
            long actualItems = lane.unsubmittedItems + itemCache + cellItems[lane.id] + (slot == null ? 0 : slot.stackSize) + lane.deliveredItems;
            long actualFluid = lane.unsubmittedFluid + fluidCache + cellFluid[lane.id] + lane.tank.tank.getFluidAmount() + lane.deliveredFluid;
            require(actualItems == lane.initialItems, "Item conservation lane=" + lane.id + " tick=" + ticks + " expected=" + lane.initialItems + " actual=" + actualItems + " cache=" + itemCache + " cell=" + cellItems[lane.id]);
            require(actualFluid == lane.initialFluid, "Fluid conservation lane=" + lane.id + " tick=" + ticks + " expected=" + lane.initialFluid + " actual=" + actualFluid + " cache=" + fluidCache + " cell=" + cellFluid[lane.id]);
        }
        checks++;
    }

    private static int lane(NBTTagCompound tag) { require(tag != null && tag.hasKey("wirelessAuditLane"), "Every stored resource retains its fixture NBT"); int id = tag.getInteger("wirelessAuditLane"); require(id >= 0 && id < 12, "Known resource lane"); return id; }
    private int fluidLane(FluidStack stack) { for (Lane lane : lanes) if (lane.fluid.isFluidEqual(stack)) return lane.id; throw new AssertionError("Unexpected fluid " + stack.getFluid().getName()); }
    private boolean done() { for (Lane lane : lanes) if (lane.deliveredItems != lane.initialItems || lane.deliveredFluid != lane.initialFluid) return false; return true; }
    private String progress() { long items = 0, fluids = 0, expectedItems = 0, expectedFluid = 0; for (Lane lane : lanes) { items += lane.deliveredItems; fluids += lane.deliveredFluid; expectedItems += lane.initialItems; expectedFluid += lane.initialFluid; } return "tick=" + ticks + " delivered=" + items + "/" + expectedItems + " items," + fluids + "/" + expectedFluid + " mB, conservationChecks=" + checks + ", cuts=" + cuts + ", phase=" + phase; }
    private boolean online() { for (Lane lane : lanes) for (TileEntity tile : new TileEntity[] {lane.itemFeed, lane.fluidFeed, lane.itemExport, lane.fluidExport}) if (!"online".equals(WirelessRuntime.binding(tile).status())) return false; return true; }
    private void bind(TileEntity tile, int source) { WirelessBinding binding = WirelessRuntime.binding(tile); require(binding.bind(networks[source], player(tile)), "Native cross-dimensional binding accepted"); }
    private static EntityPlayerMP player(TileEntity tile) { return FakePlayerFactory.getMinecraft((WorldServer) tile.getWorldObj()); }
    private static WorldServer world(int index) { int dimension = DIMS[index]; if (DimensionManager.getWorld(dimension) == null) DimensionManager.initDimension(dimension); return DimensionManager.getWorld(dimension); }
    private void keep(WorldServer world) {
        ForgeChunkManager.Ticket ticket = ForgeChunkManager.requestTicket(mod, world, ForgeChunkManager.Type.NORMAL); require(ticket != null, "Fixture chunk ticket allocated"); tickets.add(ticket);
        for (int x = X / 16 - 1; x <= X / 16 + 3; x++) for (int z = Z / 16 - 1; z <= Z / 16 + 1; z++) { world.theChunkProviderServer.loadChunk(x, z); ForgeChunkManager.forceChunk(ticket, new ChunkCoordIntPair(x, z)); }
        world.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
    }
    private void source(int index) {
        WorldServer world = world(index);
        ae(world, AEApi.instance().definitions().blocks().creativeEnergyController(), X, Y, Z);
        drives[index] = (TileDrive) ae(world, AEApi.instance().definitions().blocks().drive(), X - 1, Y, Z);
        drives[index].setInventorySlotContents(0, AEApi.instance().definitions().items().cell1k().maybeStack(1).get());
        drives[index].setInventorySlotContents(1, new ItemStack(ItemAndBlockHolder.CELL1KM));
        world.setBlock(X, Y + 1, Z, WirelessContent.accessPoint, 0, 3);
        points[index] = (TileNetworkAccessPoint) world.getTileEntity(X, Y + 1, Z); points[index].placed(player(points[index]), new ItemStack(WirelessContent.accessPoint));
    }
    private static TileEntity ae(WorldServer world, IBlockDefinition definition, int x, int y, int z) { ItemStack stack = definition.maybeStack(1).get(); world.setBlock(x, y, z, Block.getBlockFromItem(stack.getItem()), stack.getItemDamage(), 3); return world.getTileEntity(x, y, z); }
    private static TileWirelessBus device(WorldServer world, WirelessAEType type, int x, int z) { ItemStack stack = type.stack(); Block block = Block.getBlockFromItem(stack.getItem()); world.setBlock(x, Y, z, block, 5, 3); TileWirelessBus tile = (TileWirelessBus) world.getTileEntity(x, Y, z); block.onBlockPlacedBy(world, x, Y, z, player(tile), stack); require(tile.face(ForgeDirection.WEST), "Exporter faces real destination"); return tile; }
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void configure(TileWirelessBus tile, appeng.api.storage.data.IAEStack stack) {
        PartSharedItemBus bus = (PartSharedItemBus) tile.part();
        bus.getAEInventoryByName(StorageName.CONFIG).putAEStackInSlot(0, stack);
        net.minecraft.inventory.IInventory upgrades = bus.getInventoryByName("upgrades");
        require(upgrades.getSizeInventory() >= 4 && upgrades.getInventoryStackLimit() == 1, "Native bus has four legal single-card slots");
        for (int slot = 0; slot < 4; slot++) {
            ItemStack card = AEApi.instance().definitions().materials().cardSpeed().maybeStack(1).get();
            require(upgrades.isItemValidForSlot(slot, card), "Native slot accepts speed card");
            upgrades.setInventorySlotContents(slot, card);
        }
        require(bus.getInstalledUpgrades(appeng.api.config.Upgrades.SPEED) == 4, "Native exporter actually has four installed speed cards");
    }
    private static BaseMetaTileEntity gt(WorldServer world, int x, int z, int id) { world.setBlock(x, Y, z, GregTechAPI.sBlockMachines, 0, 3); BaseMetaTileEntity tile = (BaseMetaTileEntity) world.getTileEntity(x, Y, z); tile.setInitialValuesAsNBT(null, (short) id); tile.setFrontFacing(ForgeDirection.NORTH); tile.setOwnerUuid(player(tile).getUniqueID()); tile.setOwnerName(player(tile).getCommandSenderName()); tile.enableWorking(); return tile; }
    private void recover() {
        WorldServer nether = world(1); points[1] = (TileNetworkAccessPoint) nether.getTileEntity(X, Y + 1, Z); drives[1] = (TileDrive) nether.getTileEntity(X - 1, Y, Z);
        require(points[1] != null && drives[1] != null && networks[1].equals(points[1].network()), "Reloaded source retains numbered identity");
        for (Lane lane : lanes) {
            if (lane.feedDim == 1) { lane.itemFeed = (BaseMetaTileEntity) nether.getTileEntity(lane.x, Y, Z + 8); lane.fluidFeed = (BaseMetaTileEntity) nether.getTileEntity(lane.x, Y, Z + 12); }
            if (lane.sinkDim == 1) { lane.itemExport = (TileWirelessBus) nether.getTileEntity(lane.x + 1, Y, Z + 16); lane.fluidExport = (TileWirelessBus) nether.getTileEntity(lane.x + 1, Y, Z + 20); lane.chest = (TileEntityChest) nether.getTileEntity(lane.x, Y, Z + 16); lane.tank = (TileCertusQuartzTank) nether.getTileEntity(lane.x, Y, Z + 20); }
            require(lane.itemFeed != null && lane.fluidFeed != null && lane.itemExport != null && lane.fluidExport != null && lane.chest != null && lane.tank != null, "All endpoints and destinations reloaded from disk");
        }
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
