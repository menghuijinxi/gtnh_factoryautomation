package dev.gtnh.factoryautomation.monitor;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.FactoryAutomation;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.interfaces.tileentity.IMachineProgress;

/** One server-thread directory and bounded work queue, shared by every viewer and processing hook. */
public final class MonitorRuntime {

    private static MonitorData data;
    private static final Map<String, WeakReference<Chunk>> pending = new LinkedHashMap<>();
    private static final Map<String, Long> retryAt = new HashMap<>();
    private static final Map<String, WeakReference<Chunk>> retries = new HashMap<>();
    private static final Map<MachineLocation, Live> live = new HashMap<>();
    private static final Map<String, Set<MachineLocation>> liveChunks = new HashMap<>();
    private static final Map<UUID, String> memberships = new HashMap<>();
    private static final Map<String, Long> viewers = new HashMap<>();
    private static final Set<UUID> changedMembers = new HashSet<>();
    private static final Set<String> failures = new HashSet<>();
    private static long tick, lastClock, clockRemainder;
    private static boolean bootstrapped, attemptedLoad;
    private static Iterator<Live> audit = Collections.emptyIterator();
    private static Scan scan;

    private static final class Live {

        final MachineLocation location;
        final WeakReference<TileEntity> tile;
        final WeakReference<IMetaTileEntity> meta;
        net.minecraft.nbt.NBTTagCompound snapshot;
        long sampled;

        Live(MachineLocation location, TileEntity tile, IMetaTileEntity meta) {
            this.location = location;
            this.tile = new WeakReference<>(tile);
            this.meta = new WeakReference<>(meta);
        }
    }

    private static final class Scan {

        final WeakReference<Chunk> chunk;
        final Iterator<?> candidates;
        final Set<MachineLocation> missing;

        Scan(Chunk chunk) {
            this.chunk = new WeakReference<>(chunk);
            candidates = new ArrayList<>(chunk.chunkTileEntityMap.values()).iterator();
            missing = data.directory.chunk(chunkKey(chunk));
        }
    }

    public static void init() {
        MonitorRuntime runtime = new MonitorRuntime();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(runtime);
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(runtime);
        MonitorTeams.init();
    }

    public static void start() {
        stop();
        MonitorHooks.changed = MonitorRuntime::queue;
        MonitorHooks.paused = MonitorRuntime::resumeClock;
    }

    public static void stop() {
        MonitorNetwork.clear();
        MonitorHooks.changed = null;
        MonitorHooks.paused = null;
        pending.clear();
        retryAt.clear();
        retries.clear();
        live.clear();
        liveChunks.clear();
        memberships.clear();
        viewers.clear();
        changedMembers.clear();
        failures.clear();
        data = null;
        bootstrapped = false;
        attemptedLoad = false;
        scan = null;
        audit = Collections.emptyIterator();
        tick = lastClock = clockRemainder = 0;
        MonitorTeams.revision++;
        ProductionContext.clear();
    }

    public static MonitorData data() {
        return data;
    }

    public static long tick() {
        return tick;
    }

    public static void membershipChanged(UUID player) {
        changedMembers.add(player);
    }

    public static void membershipSettled(UUID player) {
        changedMembers.remove(player);
        if (data != null) access(player);
    }

    public static String access(UUID player) {
        if (data == null || changedMembers.contains(player)) return null;
        String scope = MonitorTeams.scope(player, data);
        if (scope != null) {
            String previous = memberships.put(player, scope);
            if (!scope.equals(previous)) MonitorTeams.revision++;
            if (scope.startsWith("t:")) data.directory.migratePersonal(MonitorTeams.personal(player, data), scope);
        }
        return scope;
    }

    public static String owner(IGregTechTileEntity tile) {
        if (data == null || !tile.isServerSide()) return null;
        MachineLocation location = location(tile);
        MachineDirectory.Entry entry = data.directory.get(location);
        if (entry == null || entry.scope.isEmpty()
            || tile instanceof MonitorTileIdentity identity
                && !entry.id.equals(identity.factoryautomation$monitorIdentity())) {
            TileEntity actual = loaded(location);
            if (actual == tile) discover(actual);
            entry = data.directory.get(location);
        }
        return entry == null || entry.scope.isEmpty() ? null : entry.scope;
    }

    public static void record(IGregTechTileEntity tile, MonitorResource resource, boolean output, long amount) {
        if (data == null || amount <= 0) return;
        try {
            String scope = owner(tile);
            if (scope == null) data.ledger.unassignedEvents++;
            else data.ledger.record(scope, resource, output, amount);
            data.markDirty();
        } catch (RuntimeException | LinkageError failure) {
            failure("record", failure);
        }
    }

    public static void failure(String operation, Throwable failure) {
        if (failures.add(operation))
            FactoryAutomation.LOG.error("Machine monitor {} failed; machine processing continues", operation, failure);
    }

    public static int failures() {
        return failures.size();
    }

    public static void watch(String scope) {
        viewers.put(scope, tick + 40);
    }

    public static net.minecraft.nbt.NBTTagCompound cached(MachineDirectory.Entry entry) {
        Live current = live.get(entry.location);
        if (!entry.online || current == null) return MonitorMachine.snapshot(entry, null, false);
        if (current.snapshot != null) return current.snapshot;
        net.minecraft.nbt.NBTTagCompound unknown = MonitorMachine.snapshot(entry, null, false);
        unknown.setString("state", "unknown");
        return unknown;
    }

    public static MachineLocation location(IGregTechTileEntity tile) {
        return new MachineLocation(
            tile.getWorld().provider.dimensionId,
            tile.getXCoord(),
            tile.getYCoord(),
            tile.getZCoord());
    }

    public static String chunkKey(Chunk chunk) {
        return chunk.worldObj.provider.dimensionId + ":" + chunk.xPosition + ":" + chunk.zPosition;
    }

    public static void queue(Chunk chunk) {
        if (chunk.worldObj == null || chunk.worldObj.isRemote || !chunk.isChunkLoaded) return;
        pending.put(chunkKey(chunk), new WeakReference<>(chunk));
    }

    @SubscribeEvent
    public void loaded(ChunkEvent.Load event) {
        if (!event.world.isRemote) queue(event.getChunk());
    }

    @SubscribeEvent
    public void unloaded(ChunkEvent.Unload event) {
        if (!event.world.isRemote) sleep(chunkKey(event.getChunk()));
    }

    @SubscribeEvent
    public void unloaded(WorldEvent.Unload event) {
        if (event.world.isRemote) return;
        String prefix = event.world.provider.dimensionId + ":";
        for (String key : new ArrayList<>(liveChunks.keySet())) if (key.startsWith(prefix)) sleep(key);
        pending.keySet()
            .removeIf(key -> key.startsWith(prefix));
        retries.keySet()
            .removeIf(key -> key.startsWith(prefix));
        retryAt.keySet()
            .removeIf(key -> key.startsWith(prefix));
    }

    private static void sleep(String key) {
        pending.remove(key);
        retries.remove(key);
        retryAt.remove(key);
        if (scan != null && scan.chunk.get() != null && chunkKey(scan.chunk.get()).equals(key)) scan = null;
        Set<MachineLocation> positions = liveChunks.remove(key);
        if (positions != null) for (MachineLocation position : positions) live.remove(position);
        if (data != null) {
            data.directory.dormant(key);
            data.markDirty();
        }
        audit = Collections.emptyIterator();
    }

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || MonitorHooks.changed == null) return;
        tick++;
        if (data == null && !attemptedLoad && DimensionManager.getWorld(0) != null) {
            attemptedLoad = true;
            try {
                data = MonitorData.get();
            } catch (RuntimeException | LinkageError failure) {
                failure("loadCheckpoint", failure);
            }
        }
        if (data == null) return;
        long now = System.nanoTime();
        if (lastClock != 0) {
            long delta = Math.max(0, now - lastClock) + clockRemainder;
            data.ledger.elapsedMillis += delta / 1_000_000L;
            clockRemainder = delta % 1_000_000L;
        }
        lastClock = now;
        data.markDirty();
        for (UUID player : new ArrayList<>(changedMembers)) {
            changedMembers.remove(player);
            access(player);
        }
        if (!bootstrapped) {
            for (WorldServer world : DimensionManager.getWorlds())
                for (Object chunk : world.theChunkProviderServer.loadedChunks) queue((Chunk) chunk);
            bootstrapped = true;
        }
        for (Iterator<Map.Entry<String, Long>> retry = retryAt.entrySet()
            .iterator(); retry.hasNext();) {
            Map.Entry<String, Long> entry = retry.next();
            if (entry.getValue() > tick) continue;
            WeakReference<Chunk> reference = retries.remove(entry.getKey());
            retry.remove();
            if (reference != null && reference.get() != null) queue(reference.get());
        }
        long deadline = now + 1_000_000L;
        int remaining = 128;
        while (remaining-- > 0 && System.nanoTime() < deadline) {
            if (scan == null) {
                Iterator<Map.Entry<String, WeakReference<Chunk>>> iterator = pending.entrySet()
                    .iterator();
                if (!iterator.hasNext()) break;
                Chunk chunk = iterator.next()
                    .getValue()
                    .get();
                iterator.remove();
                if (chunk == null || !current(chunk)) continue;
                scan = new Scan(chunk);
            }
            Chunk chunk = scan.chunk.get();
            if (chunk == null || !current(chunk)) {
                scan = null;
                continue;
            }
            if (scan.candidates.hasNext()) {
                Object candidate = scan.candidates.next();
                if (candidate instanceof TileEntity tile
                    && chunk.chunkTileEntityMap.get(new ChunkPosition(tile.xCoord & 15, tile.yCoord, tile.zCoord & 15))
                        == tile) {
                    MachineLocation location = new MachineLocation(
                        chunk.worldObj.provider.dimensionId,
                        tile.xCoord,
                        tile.yCoord,
                        tile.zCoord);
                    if (!tile.isInvalid() && tile instanceof IGregTechTileEntity && tile instanceof IMachineProgress)
                        scan.missing.remove(location);
                    try {
                        discover(tile);
                    } catch (RuntimeException | LinkageError e) {
                        failure(
                            "discover:" + tile.getClass()
                                .getName(),
                            e);
                    }
                }
            } else {
                for (MachineLocation missing : scan.missing) remove(missing);
                scan = null;
            }
        }
        // Reconcile only known loaded objects, including MetaTileEntity replacements and delayed initialization.
        if (!audit.hasNext()) audit = new ArrayList<>(live.values()).iterator();
        for (int i = 0; i < 32 && audit.hasNext() && System.nanoTime() < deadline; i++) {
            Live candidate = audit.next();
            TileEntity tile = loaded(candidate.location);
            if (tile == null || tile.isInvalid()
                || tile != candidate.tile.get()
                || !(tile instanceof IGregTechTileEntity gt)
                || gt.getMetaTileEntity() != candidate.meta.get()) {
                if (tile != null) queueLoaded(tile);
                else if (loadedChunk(candidate.location) != null) remove(candidate.location);
            } else {
                MachineDirectory.Entry entry = data.directory.get(candidate.location);
                if (entry != null && viewers.getOrDefault(entry.scope, 0L) >= tick) snapshot(entry, false);
            }
        }
        viewers.values()
            .removeIf(expires -> expires < tick);
    }

    public static void resumeClock() {
        lastClock = 0;
    }

    private static boolean current(Chunk chunk) {
        WorldServer world = DimensionManager.getWorld(chunk.worldObj.provider.dimensionId);
        return chunk.isChunkLoaded && world == chunk.worldObj
            && world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(
                net.minecraft.world.ChunkCoordIntPair.chunkXZ2Int(chunk.xPosition, chunk.zPosition)) == chunk;
    }

    private static Chunk loadedChunk(MachineLocation location) {
        WorldServer world = DimensionManager.getWorld(location.dimension);
        if (world == null) return null;
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap
            .getValueByKey(net.minecraft.world.ChunkCoordIntPair.chunkXZ2Int(location.x >> 4, location.z >> 4));
        return chunk == null || !chunk.isChunkLoaded ? null : chunk;
    }

    public static TileEntity loaded(MachineLocation location) {
        Chunk chunk = loadedChunk(location);
        return chunk == null ? null
            : (TileEntity) chunk.chunkTileEntityMap
                .get(new ChunkPosition(location.x & 15, location.y, location.z & 15));
    }

    private static void queueLoaded(TileEntity tile) {
        Chunk chunk = loadedChunk(
            new MachineLocation(tile.getWorldObj().provider.dimensionId, tile.xCoord, tile.yCoord, tile.zCoord));
        if (chunk != null) queue(chunk);
    }

    private static void retryLoaded(TileEntity tile) {
        Chunk chunk = loadedChunk(
            new MachineLocation(tile.getWorldObj().provider.dimensionId, tile.xCoord, tile.yCoord, tile.zCoord));
        if (chunk == null) return;
        String key = chunkKey(chunk);
        retryAt.putIfAbsent(key, tick + 100);
        retries.put(key, new WeakReference<>(chunk));
    }

    private static void remove(MachineLocation location) {
        data.directory.remove(location);
        live.remove(location);
        Set<MachineLocation> positions = liveChunks.get(location.chunk());
        if (positions != null) positions.remove(location);
        data.markDirty();
    }

    private static void discover(TileEntity tile) {
        if (data == null || tile.isInvalid()
            || !(tile instanceof IGregTechTileEntity gt)
            || !(tile instanceof IMachineProgress)) return;
        IMetaTileEntity machine = gt.getMetaTileEntity();
        if (machine == null) {
            retryLoaded(tile);
            return;
        }
        MachineLocation location = location(gt);
        Live previous = live.get(location);
        MachineDirectory.Entry known = data.directory.get(location);
        UUID identity = tile instanceof MonitorTileIdentity persistent ? persistent.factoryautomation$monitorIdentity()
            : null;
        boolean replaced = identity != null && known != null ? !identity.equals(known.id)
            : previous != null && previous.tile.get() != tile;
        String scope = MonitorTeams.scope(gt.getOwnerUuid(), data);
        String name = machine.getMetaName();
        net.minecraft.item.ItemStack icon = machine.getStackForm(1);
        if (icon != null) name = icon.getDisplayName();
        MachineDirectory.Entry entry = data.directory.discover(
            location,
            machine.getClass()
                .getName(),
            name,
            scope == null ? "" : scope,
            replaced,
            System.currentTimeMillis());
        if (identity != null) entry.id = identity;
        entry.facility = machine instanceof gregtech.api.metatileentity.implementations.MTEHatch;
        if (previous == null || previous.tile.get() != tile || previous.meta.get() != machine)
            live.put(location, new Live(location, tile, machine));
        liveChunks.computeIfAbsent(location.chunk(), ignored -> new HashSet<>())
            .add(location);
        if (scope == null || scope.isEmpty()) retryLoaded(tile);
        data.markDirty();
    }

    public static net.minecraft.nbt.NBTTagCompound snapshot(MachineDirectory.Entry entry, boolean details) {
        Live current = live.get(entry.location);
        if (!entry.online || current == null) return MonitorMachine.snapshot(entry, null, details);
        TileEntity tile = loaded(entry.location);
        if (tile != current.tile.get() || tile == null || tile.isInvalid())
            return MonitorMachine.snapshot(entry, null, details);
        if (!details && current.snapshot != null && tick - current.sampled < 20)
            return (net.minecraft.nbt.NBTTagCompound) current.snapshot.copy();
        net.minecraft.nbt.NBTTagCompound result = MonitorMachine.snapshot(entry, (IGregTechTileEntity) tile, details);
        if (!details) {
            current.snapshot = result;
            current.sampled = tick;
        }
        return result;
    }
}
