package dev.gtnh.assemblyprobe;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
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
import appeng.api.config.Actionable;
import appeng.api.definitions.IBlockDefinition;
import appeng.api.networking.security.PlayerSource;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.helpers.AENetworkProxy;
import appeng.parts.automation.PartSharedItemBus;
import appeng.tile.storage.TileDrive;
import appeng.util.Platform;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import com.glodblock.github.loader.ItemAndBlockHolder;
import dev.gtnh.factoryautomation.ae.wireless.TileNetworkAccessPoint;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessBus;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessEnergyReceiver;
import dev.gtnh.factoryautomation.ae.wireless.WirelessAEType;
import dev.gtnh.factoryautomation.ae.wireless.WirelessBinding;
import dev.gtnh.factoryautomation.ae.wireless.WirelessContent;
import dev.gtnh.factoryautomation.ae.wireless.WirelessDevice;
import dev.gtnh.factoryautomation.ae.wireless.WirelessNetworkData;
import dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Real AE grids in three Forge dimensions and native source-dimension unload/reload. */
public final class WirelessMultiWorldAudit {
    private static final int X = 1280, Y = 90, Z = 1280;
    private final Consumer<String> log;
    private Object mod;
    private final List<ForgeChunkManager.Ticket> tickets = new ArrayList<>();
    private final List<TileEntity> ends = new ArrayList<>();
    private TileNetworkAccessPoint a, b, c, unloadedPoint;
    private TileWirelessEnergyReceiver receiver;
    private TileWirelessBus exporter;
    private TileEntityChest chest;
    private WorldServer remoteBeforeUnload;
    private UUID saveA, netA, netB, netC;
    private int phase, ticks, since;

    public WirelessMultiWorldAudit(Consumer<String> log) { this.log = log; }

    public void initialize(Object mod) {
        this.mod = mod;
        ForgeChunkManager.setForcedChunkLoadingCallback(mod, (List<ForgeChunkManager.Ticket> old, net.minecraft.world.World world) -> {
            for (ForgeChunkManager.Ticket ticket : old) ForgeChunkManager.releaseTicket(ticket);
        });
    }

    public boolean tick(WorldServer home) throws Exception {
        if (++ticks - since > 1800) throw new AssertionError("Wireless audit timed out in phase " + phase + ": " + status());
        if (phase == 0) {
            saveA = WirelessNetworkData.get().worldId();
            WorldServer remote = remote();
            if (DimensionManager.getWorld(7) == null) DimensionManager.initDimension(7);
            WorldServer twilight = DimensionManager.getWorld(7);
            keep(home); keep(remote); keep(twilight);
            a = source(home); b = source(remote); c = source(twilight);
            ends.add(device(remote, WirelessAEType.INTERFACE, X + 32, Z));
            ends.add(device(remote, WirelessAEType.DRIVE, X + 34, Z));
            ((TileDrive) ends.get(1)).setInventorySlotContents(0, AEApi.instance().definitions().items().cell1024k().maybeStack(1).get());
            BaseMetaTileEntity hatch = gt(remote, X + 40, Z, 31900); ends.add(hatch);
            ends.add(device(home, WirelessAEType.INTERFACE, X + 32, Z));
            ends.add(device(home, WirelessAEType.DRIVE, X + 34, Z));
            ((TileDrive) ends.get(4)).setInventorySlotContents(0, AEApi.instance().definitions().items().cell1024k().maybeStack(1).get());
            remote.setBlock(X + 36, Y, Z, Blocks.chest, 0, 3);
            chest = (TileEntityChest) remote.getTileEntity(X + 36, Y, Z);
            exporter = (TileWirelessBus) device(remote, WirelessAEType.EXPORT_BUS, X + 37, Z);
            exporter.face(ForgeDirection.WEST);
            ends.add(exporter);
            ends.add(device(twilight, WirelessAEType.DUAL_INTERFACE, X + 32, Z));
            ends.add(gt(twilight, X + 40, Z, 31902));
            receiver = (TileWirelessEnergyReceiver) device(remote, WirelessAEType.ENERGY_RECEIVER, X + 42, Z);
            next(1); return false;
        }
        if (phase == 1) {
            if (!"online".equals(a.status()) || !"online".equals(b.status()) || !"online".equals(c.status())) return false;
            netA = a.network(); netB = b.network(); netC = c.network();
            require(!netA.equals(netB), "Separate physical grids in equal coordinates receive different identities");
            require(!netC.equals(netA) && !netC.equals(netB), "Twilight physical grid receives a third identity");
            require(!a.location().equals(b.location()), "Locations contain dimension identity");
            for (int i = 0; i < ends.size(); i++) require(binding(ends.get(i)).bind(i == 3 || i == 4 || i == 7 ? netB : netA, player(ends.get(i))), "Cross-dimensional endpoint binds normally");
            require(receiver.wirelessState().binding().bind(netA, player(receiver)), "Cross-dimensional energy receiver binds normally");
            insert(a.getProxy(), new ItemStack(Items.diamond, 128));
            insert(b.getProxy(), new ItemStack(Items.emerald, 96));
            insert(a.getProxy(), new FluidStack(FluidRegistry.WATER, 16000));
            insert(b.getProxy(), new FluidStack(FluidRegistry.LAVA, 8000));
            ((PartSharedItemBus<?>) exporter.part()).getAEInventoryByName(appeng.api.storage.StorageName.CONFIG).putAEStackInSlot(0, AEItemStack.create(new ItemStack(Items.diamond)));
            next(2); return false;
        }
        if (phase == 2) {
            if (!online() || chestCount() != 128) return false;
            verifyGridsAndStock();
            require(receiver.wirelessState().binding().energySource() != null, "Remote receiver resolves actual source energy grid");
            require(receiver.getProxy().getNode().getGrid() != a.getProxy().getNode().getGrid(), "Energy receiver does not merge child and source grids");
            double drawn = receiver.extractAEPower(64, Actionable.MODULATE, new HashSet<>());
            require(drawn == 64, "Remote receiver extracts exactly 64 AE");
            log.accept("PASS: equal XYZ in dimensions 0/-1/7 use three different numbered networks; native wireless interface, dual interface, drive, GT item/fluid input hatches, export bus and energy receiver connect across dimensions. Native exporter delivered exactly 128 diamonds into a real chest; fluid inventories remain separate (16000 water / 8000 lava), 96 emeralds remain in the other network; receiver draws 64 AE without joining grids.");
            remoteBeforeUnload = DimensionManager.getWorld(-1);
            unloadedPoint = b;
            for (ForgeChunkManager.Ticket ticket : new ArrayList<>(tickets)) if (ticket.world == remoteBeforeUnload) { ForgeChunkManager.releaseTicket(ticket); tickets.remove(ticket); }
            DimensionManager.unloadWorld(-1);
            next(3); return false;
        }
        if (phase == 3) {
            if (DimensionManager.getWorld(-1) != null || ticks - since < 60) return false;
            require(!WirelessRuntime.loaded(b) && !WirelessRuntime.loaded(ends.get(0)), "Old dimension tiles are no longer loaded");
            require(!"online".equals(binding(ends.get(3)).status()), "Remaining child cannot stay online to unloaded source");
            require(!proxy(ends.get(3)).isActive(), "Native child node loses source power/channel");
            require("online".equals(binding(ends.get(6)).status()), "Twilight endpoint to overworld stays online");
            require(!"online".equals(binding(ends.get(7)).status()), "Twilight endpoint to Nether source disconnects");
            require(WirelessRuntime.pointCount(netB) == 1, "Unloaded dimension membership is retained");
            require(!WirelessNetworkData.get().directory().delete(netB), "Cannot delete an unloaded live number");
            require(items(a.getProxy(), Items.emerald) == 0, "Other numbered network never leaks unloaded stock");
            WorldServer reloaded = remote(); require(reloaded != remoteBeforeUnload, "Native dimension creates a new WorldServer");
            keep(reloaded);
            recover(home, reloaded);
            next(4); return false;
        }
        if (phase == 4) {
            if (!online() || !"online".equals(a.status()) || !"online".equals(b.status())) return false;
            require(netA.equals(a.network()) && netB.equals(b.network()), "Reload keeps both network identities");
            verifyGridsAndStock();
            require(!WirelessRuntime.loaded(unloadedPoint), "Old WorldServer instance cannot supply a live point");
            require(WirelessRuntime.pointCount(netA) == 1 && WirelessRuntime.pointCount(netB) == 1, "No duplicate/pruned membership after reload");
            require(WirelessRuntime.pointCount(netC) == 1 && netC.equals(c.network()), "Twilight source identity remains independent");
            save(home); save(DimensionManager.getWorld(-1));
            try (FileInputStream input = new FileInputStream(home.getSaveHandler().getMapFileFromName("factoryautomation_wireless_networks"))) {
                NBTTagCompound disk = CompressedStreamTools.readCompressed(input).getCompoundTag("data");
                WirelessNetworkData reloaded = new WirelessNetworkData("audit"); reloaded.readFromNBT(disk);
                require(saveA.equals(reloaded.worldId()) && reloaded.directory().pointCount(netA) == 1 && reloaded.directory().pointCount(netB) == 1 && reloaded.directory().pointCount(netC) == 1, "Disk retains save UUID and memberships across three dimensions");
            }
            log.accept("PASS: actual dimension -1 unloaded for 60 ticks: surviving endpoint disconnected, number remained reserved, no stock leaked. Reinitializing the dimension restored native connections and exact chest/item/fluid counts; actual .dat file preserves both locations and save UUID.");
            log.accept("SCOPE: actual dimensions 0, -1 and 7 in one GTNH server; fixture provides creative AE power and keeps test chunks loaded except during explicit dimension unload. No third-party multiworld server plugin tested.");
            release(); return true;
        }
        throw new AssertionError("Unexpected audit phase " + phase);
    }
    private void next(int phase) { this.phase = phase; since = ticks; }
    private String status() { String s = ""; for (TileEntity tile : ends) s += binding(tile).status() + ","; return s; }
    private void release() { for (ForgeChunkManager.Ticket ticket : tickets) ForgeChunkManager.releaseTicket(ticket); tickets.clear(); }
    private void keep(WorldServer world) {
        ForgeChunkManager.Ticket ticket = ForgeChunkManager.requestTicket(mod, world, ForgeChunkManager.Type.NORMAL);
        require(ticket != null, "Fixture chunk-loading ticket allocated"); tickets.add(ticket);
        for (int x = X / 16 - 1; x <= X / 16 + 3; x++) for (int z = Z / 16 - 1; z <= Z / 16 + 1; z++) {
            world.theChunkProviderServer.loadChunk(x, z); ForgeChunkManager.forceChunk(ticket, new ChunkCoordIntPair(x, z));
        }
        world.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
    }
    private static WorldServer remote() { if (DimensionManager.getWorld(-1) == null) DimensionManager.initDimension(-1); return DimensionManager.getWorld(-1); }
    private static void save(WorldServer world) throws Exception { world.saveAllChunks(true, null); world.mapStorage.saveAllData(); }
    private static EntityPlayerMP player(TileEntity tile) { return FakePlayerFactory.getMinecraft((WorldServer) tile.getWorldObj()); }
    private static WirelessBinding binding(TileEntity tile) { return WirelessRuntime.binding(tile); }
    private static AENetworkProxy proxy(TileEntity tile) { return tile instanceof WirelessDevice d ? d.wirelessState().proxy() : binding(tile).endpoint().proxy(); }
    private boolean online() { for (TileEntity tile : ends) if (!"online".equals(binding(tile).status())) return false; return true; }
    private int chestCount() { int count = 0; for (int i = 0; i < chest.getSizeInventory(); i++) { ItemStack stack = chest.getStackInSlot(i); if (stack != null) { require(stack.getItem() == Items.diamond, "Only diamonds exported"); count += stack.stackSize; } } return count; }
    private void verifyGridsAndStock() throws Exception {
        for (int i = 0; i < ends.size(); i++) require(proxy(ends.get(i)).getNode().getGrid() == (i == 3 || i == 4 || i == 7 ? b : a).getProxy().getNode().getGrid(), "Correct source grid across dimensions");
        require(a.getProxy().getNode().getGrid() != b.getProxy().getNode().getGrid(), "Two numbered networks remain distinct");
        require(chestCount() == 128 && items(a.getProxy(), Items.diamond) == 0, "Exact exported item conservation");
        require(items(a.getProxy(), Items.emerald) == 0 && items(b.getProxy(), Items.emerald) == 96, "No item crosses into wrong number");
        require(fluid(a.getProxy(), FluidRegistry.WATER) == 16000 && fluid(a.getProxy(), FluidRegistry.LAVA) == 0, "Network A fluid stock exact");
        require(fluid(b.getProxy(), FluidRegistry.LAVA) == 8000 && fluid(b.getProxy(), FluidRegistry.WATER) == 0, "Network B fluid stock exact");
        AENetworkProxy remote = proxy(ends.get(0));
        PlayerSource action = new PlayerSource(player((TileEntity) remote.getMachine()), null);
        IAEFluidStack request = AEFluidStack.create(new FluidStack(FluidRegistry.WATER, 250));
        IAEFluidStack taken = remote.getStorage().getFluidInventory().extractItems(request, Actionable.MODULATE, action);
        require(taken != null && taken.getStackSize() == 250, "Cross-dimensional fluid extraction returns exact amount");
        require(remote.getStorage().getFluidInventory().injectItems(taken, Actionable.MODULATE, action) == null, "Cross-dimensional fluid reinsertion exact");
    }
    private void recover(WorldServer home, WorldServer remote) {
        a = (TileNetworkAccessPoint) home.getTileEntity(X, Y + 1, Z); b = (TileNetworkAccessPoint) remote.getTileEntity(X, Y + 1, Z);
        ends.clear(); ends.add(remote.getTileEntity(X + 32, Y, Z)); ends.add(remote.getTileEntity(X + 34, Y, Z)); ends.add(remote.getTileEntity(X + 40, Y, Z));
        ends.add(home.getTileEntity(X + 32, Y, Z)); ends.add(home.getTileEntity(X + 34, Y, Z));
        exporter = (TileWirelessBus) remote.getTileEntity(X + 37, Y, Z); ends.add(exporter);
        ends.add(DimensionManager.getWorld(7).getTileEntity(X + 32, Y, Z)); ends.add(DimensionManager.getWorld(7).getTileEntity(X + 40, Y, Z));
        receiver = (TileWirelessEnergyReceiver) remote.getTileEntity(X + 42, Y, Z); chest = (TileEntityChest) remote.getTileEntity(X + 36, Y, Z);
        require(a != null && b != null && !ends.contains(null) && receiver != null && chest != null, "All native fixture tiles reloaded from disk");
    }
    private static long items(AENetworkProxy proxy, net.minecraft.item.Item item) throws Exception {
        IAEItemStack stack = proxy.getStorage().getItemInventory().getStorageList().findPrecise(AEItemStack.create(new ItemStack(item)));
        return stack == null ? 0 : stack.getStackSize();
    }
    private static long fluid(AENetworkProxy proxy, net.minecraftforge.fluids.Fluid fluid) throws Exception {
        IAEFluidStack stack = proxy.getStorage().getFluidInventory().getStorageList().findPrecise(AEFluidStack.create(new FluidStack(fluid, 1)));
        return stack == null ? 0 : stack.getStackSize();
    }
    private static void insert(AENetworkProxy proxy, ItemStack stack) throws Exception {
        require(Platform.poweredInsert(proxy.getEnergy(), proxy.getStorage().getItemInventory(), AEItemStack.create(stack), new PlayerSource(player((TileEntity) proxy.getMachine()), null)) == null, "Actual AE item cell accepts stock");
    }
    private static void insert(AENetworkProxy proxy, FluidStack stack) throws Exception {
        require(Platform.poweredInsert(proxy.getEnergy(), proxy.getStorage().getFluidInventory(), AEFluidStack.create(stack), new PlayerSource(player((TileEntity) proxy.getMachine()), null)) == null, "Actual AE fluid cell accepts stock");
    }
    private static TileNetworkAccessPoint source(WorldServer world) {
        ae(world, AEApi.instance().definitions().blocks().creativeEnergyController(), X, Y, Z);
        TileDrive drive = (TileDrive) ae(world, AEApi.instance().definitions().blocks().drive(), X - 1, Y, Z);
        drive.setInventorySlotContents(0, AEApi.instance().definitions().items().cell1024k().maybeStack(1).get()); drive.setInventorySlotContents(1, new ItemStack(ItemAndBlockHolder.CELL1024KM));
        world.setBlock(X, Y + 1, Z, WirelessContent.accessPoint, 0, 3);
        TileNetworkAccessPoint point = (TileNetworkAccessPoint) world.getTileEntity(X, Y + 1, Z); point.placed(player(point), new ItemStack(WirelessContent.accessPoint)); return point;
    }
    private static TileEntity device(WorldServer world, WirelessAEType type, int x, int z) {
        ItemStack stack = type.stack(); Block block = Block.getBlockFromItem(stack.getItem());
        world.setBlock(x, Y, z, block, 5, 3); TileEntity tile = world.getTileEntity(x, Y, z);
        block.onBlockPlacedBy(world, x, Y, z, player(tile), stack); return tile;
    }
    private static TileEntity ae(WorldServer world, IBlockDefinition definition, int x, int y, int z) {
        ItemStack stack = definition.maybeStack(1).get(); world.setBlock(x, y, z, Block.getBlockFromItem(stack.getItem()), stack.getItemDamage(), 3); return world.getTileEntity(x, y, z);
    }
    private static BaseMetaTileEntity gt(WorldServer world, int x, int z, int id) {
        world.setBlock(x, Y, z, GregTechAPI.sBlockMachines, 0, 3); BaseMetaTileEntity tile = (BaseMetaTileEntity) world.getTileEntity(x, Y, z);
        tile.setInitialValuesAsNBT(null, (short) id); tile.setFrontFacing(ForgeDirection.NORTH); tile.setOwnerUuid(player(tile).getUniqueID()); tile.setOwnerName(player(tile).getCommandSenderName()); tile.enableWorking(); return tile;
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
