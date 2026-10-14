package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.mojang.authlib.GameProfile;

import appeng.api.config.SecurityPermissions;
import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.MemoryCardMessages;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.pathing.ControllerState;
import appeng.api.networking.pathing.IPathingGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.ISecurityProvider;
import appeng.api.util.AEColor;
import appeng.core.worlddata.IWorldData;
import appeng.core.worlddata.IWorldPlayerData;
import appeng.core.worlddata.WorldData;
import appeng.me.cache.EnergyGridCache;
import appeng.me.cache.SecurityCache;
import appeng.me.helpers.AENetworkProxy;
import appeng.tile.grid.AENetworkTile;
import appeng.util.ReadOnlyCollection;
import dev.gtnh.factoryautomation.gui.ContainerWireless;
import dev.gtnh.factoryautomation.network.WirelessRequest;
import dev.gtnh.factoryautomation.network.WirelessSnapshot;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

/** Two real server containers share loaded tiles and AE's actual security cache, without a game or save files. */
public class WirelessPermissionsTest {

    private Map<Integer, WorldServer> dimensions;
    private WorldServer previousWorld;
    private IWorldData previousData;
    private TestWorld world;
    private WirelessNetworkData data;
    private EntityPlayerMP placer;
    private EntityPlayerMP teammate;
    private NetworkDirectory.Entry entry;
    private FakeGrid main;
    private TileNetworkAccessPoint point;

    @BeforeClass
    public static void initializeVanilla() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
    }

    @Before
    @SuppressWarnings("unchecked")
    public void setup() throws Exception {
        dimensions = (Map<Integer, WorldServer>) field(DimensionManager.class, "worlds").get(null);
        world = allocate(TestWorld.class);
        world.tiles = new HashMap<>();
        field(World.class, "provider").set(world, new WorldProviderSurface());
        world.mapStorage = new MapStorage(null);
        previousWorld = dimensions.put(0, world);
        WirelessRuntime.clear();
        previousData = (IWorldData) field(WorldData.class, "instance").get(null);
        Map<UUID, Integer> ids = new HashMap<>();
        IWorldPlayerData players = proxy(IWorldPlayerData.class, (method, args) -> {
            if (method.equals("getPlayerID"))
                return ids.computeIfAbsent(((GameProfile) args[0]).getId(), id -> ids.size());
            throw new AssertionError(method);
        });
        field(WorldData.class, "instance").set(null, proxy(IWorldData.class, (method, args) -> {
            if (method.equals("playerData")) return players;
            throw new AssertionError(method);
        }));
        placer = player("placer");
        teammate = player("teammate");
        data = WirelessNetworkData.get();
        entry = data.directory()
            .create(placer.getUniqueID());
        main = new FakeGrid();
        point = point(0, entry.id, placer, main);
    }

    @After
    public void cleanup() throws Exception {
        WirelessRuntime.clear();
        field(WorldData.class, "instance").set(null, previousData);
        if (previousWorld == null) dimensions.remove(0);
        else dimensions.put(0, previousWorld);
    }

    @Test
    public void noSecurityTerminalAllowsAnotherPlayerToEditSharedNumberAndUseMemoryCard() throws Exception {
        assertFalse(main.security.isAvailable());
        assertTrue(ContainerWireless.mayConfigure(teammate, point));
        assertTrue(WirelessRuntime.visible(entry, teammate));
        ContainerWireless container = new ContainerWireless(teammate, point);
        WirelessSnapshot renamed = container.handle(request(WirelessRequest.RENAME, "", 42, "共同主网络"));
        assertEquals("", renamed.error);
        assertEquals(
            "共同主网络",
            data.directory()
                .get(entry.id).name);
        assertEquals(
            placer.getUniqueID(),
            data.directory()
                .get(entry.id).owner);
        assertTrue(point.recolourBlock(ForgeDirection.UP, AEColor.Red, teammate));
        MemoryCard card = new MemoryCard();
        teammate.inventory.setInventorySlotContents(0, new ItemStack(ToolBagTestItems.register(card)));
        teammate.setSneaking(true);
        WirelessMemoryCards.interact(teammate, point, null);
        assertEquals(MemoryCardMessages.SETTINGS_SAVED, card.message);
        TileNetworkAccessPoint second = point(1, null, placer, main);
        teammate.setSneaking(false);
        WirelessMemoryCards.interact(teammate, second, null);
        assertEquals(MemoryCardMessages.SETTINGS_LOADED, card.message);
        assertEquals(entry.id, second.network());
        assertEquals(
            2,
            data.directory()
                .pointCount(entry.id));
    }

    @Test
    public void biometricBuildPermissionAllowsTeammateAndRevocationClosesExistingContainer() throws Exception {
        main.secure();
        main.permissions.put(playerId(teammate), EnumSet.of(SecurityPermissions.BUILD));
        ContainerWireless container = new ContainerWireless(teammate, point);
        assertTrue(container.canInteractWith(teammate));
        assertEquals("", container.handle(request(WirelessRequest.RENAME, "", 5, "授权网络")).error);
        main.permissions.remove(playerId(teammate));
        assertFalse(container.canInteractWith(teammate));
        assertNull(container.handle(request(WirelessRequest.RENAME, "", 6, "未授权修改")));
        assertEquals(
            "授权网络",
            data.directory()
                .get(entry.id).name);
        assertFalse(point.recolourBlock(ForgeDirection.UP, AEColor.Blue, teammate));
        // Neither the directory creator nor the block placer bypasses AE security.
        assertFalse(ContainerWireless.mayConfigure(placer, point));
        assertFalse(WirelessRuntime.visible(entry, placer));
    }

    @Test
    public void defaultBiometricPermissionWorksAndStoragePermissionDoesNotGrantBuild() throws Exception {
        main.secure();
        main.permissions.put(-1, EnumSet.of(SecurityPermissions.BUILD));
        assertTrue(ContainerWireless.mayConfigure(teammate, point));
        assertTrue(WirelessRuntime.visible(entry, teammate));
        main.permissions.put(playerId(teammate), EnumSet.of(SecurityPermissions.INJECT, SecurityPermissions.EXTRACT));
        assertFalse(ContainerWireless.mayConfigure(teammate, point));
        assertFalse(WirelessRuntime.visible(entry, teammate));
    }

    @Test
    public void automaticNumberSelectionAndManualJoinDoNotDependOnPlacerUuid() throws Exception {
        TileNetworkAccessPoint second = point(1, null, teammate, main);
        second.updateEntity();
        assertEquals(entry.id, second.network());
        assertEquals(
            1,
            data.directory()
                .entries()
                .size());
        NetworkDirectory.Entry another = data.directory()
            .create(placer.getUniqueID());
        point(2, another.id, placer, main);
        ContainerWireless container = new ContainerWireless(teammate, second);
        assertEquals("", container.handle(request(WirelessRequest.JOIN, another.id.toString(), 0, "")).error);
        assertEquals(another.id, second.network());
        second.updateEntity();
        assertNotEquals("denied", second.status());
    }

    @Test
    public void sameNumberCannotJoinDifferentPhysicalAeNetworks() throws Exception {
        TileNetworkAccessPoint other = point(1, null, teammate, new FakeGrid());
        assertEquals("network_mismatch", other.mayJoin(entry.id, teammate));
        assertNull(other.network());
    }

    @Test
    public void bindingSomeoneElsesDeviceUsesActualBinderPermissionsAndRevocationStopsEnergy() throws Exception {
        main.secure();
        main.permissions.put(playerId(teammate), EnumSet.of(SecurityPermissions.BUILD));
        FakeGrid child = new FakeGrid();
        TileWirelessEnergyReceiver receiver = new TileWirelessEnergyReceiver();
        receiver.setWorldObj(world);
        receiver.xCoord = 3;
        world.tiles.put(3, receiver);
        field(AENetworkTile.class, "gridProxy").set(receiver, new FakeProxy(child, playerId(placer)));
        field(WirelessAEState.class, "owner").set(receiver.wirelessState(), placer.getUniqueID());
        ContainerWireless container = new ContainerWireless(teammate, receiver);
        assertEquals("", container.handle(request(WirelessRequest.BIND, entry.id.toString(), 0, "")).error);
        WirelessBinding binding = receiver.wirelessState()
            .binding();
        binding.tick(new WirelessChannels(), 20);
        assertSame(main.energy, binding.energySource());
        NBTTagCompound tag = new NBTTagCompound();
        binding.save(tag);
        assertEquals(
            teammate.getUniqueID()
                .toString(),
            tag.getCompoundTag("factoryWireless")
                .getString("boundBy"));
        assertEquals(
            playerId(teammate),
            tag.getCompoundTag("factoryWireless")
                .getInteger("playerId"));
        assertEquals(
            playerId(teammate),
            receiver.getProxy()
                .getNode()
                .getPlayerID());
        assertEquals(
            placer.getUniqueID(),
            receiver.wirelessState()
                .owner());
        main.permissions.remove(playerId(teammate));
        assertNull(binding.energySource());
        assertEquals("denied", binding.status());
        assertFalse(ContainerWireless.mayConfigure(teammate, receiver));
    }

    @Test
    public void retainedUnusedNumberIsPublicButUnloadedMembershipDoesNotLoseSecurity() throws Exception {
        WirelessRuntime.remove(point);
        world.tiles.remove(0);
        assertFalse(WirelessRuntime.visible(entry, teammate));
        assertFalse(
            data.directory()
                .delete(entry.id));
        data.directory()
            .untrack(point.location());
        assertTrue(WirelessRuntime.visible(entry, teammate));
        TileNetworkAccessPoint editor = point(1, null, placer, main);
        ContainerWireless container = new ContainerWireless(teammate, editor);
        assertEquals("", container.handle(request(WirelessRequest.DELETE, entry.id.toString(), 0, "")).error);
        assertNull(
            data.directory()
                .get(entry.id));
    }

    @Test
    public void deniedMemoryCardCannotWriteSettingsAndDistanceChecksStillApply() throws Exception {
        main.secure();
        MemoryCard card = new MemoryCard();
        ItemStack stack = new ItemStack(ToolBagTestItems.register(card));
        teammate.inventory.setInventorySlotContents(0, stack);
        teammate.setSneaking(true);
        WirelessMemoryCards.interact(teammate, point, null);
        assertEquals(MemoryCardMessages.INVALID_MACHINE, card.message);
        assertFalse(stack.hasTagCompound());
        main.permissions.put(playerId(teammate), EnumSet.of(SecurityPermissions.BUILD));
        teammate.posX = 9;
        assertFalse(ContainerWireless.mayConfigure(teammate, point));
    }

    @Test
    public void accessPointListFiltersOtherPhysicalNetworksBeforeSearchAndPagination() throws Exception {
        NetworkDirectory.Entry local = data.directory()
            .create(placer.getUniqueID());
        point(1, local.id, placer, main);
        NetworkDirectory.Entry foreign = data.directory()
            .create(teammate.getUniqueID());
        data.directory()
            .rename(foreign.id, foreign.number, "其他物理网络");
        point(2, foreign.id, teammate, new FakeGrid());
        NetworkDirectory.Entry retained = data.directory()
            .create(placer.getUniqueID());
        assertTrue(WirelessRuntime.visible(foreign, teammate));
        ContainerWireless container = new ContainerWireless(teammate, point);
        WirelessSnapshot snapshot = container.handle(request(WirelessRequest.LIST, "", 0, ""));
        assertEquals(3, snapshot.total);
        assertTrue(
            snapshot.rows.stream()
                .anyMatch(row -> row.network.equals(local.id.toString()) && row.canJoin));
        assertTrue(
            snapshot.rows.stream()
                .anyMatch(row -> row.network.equals(retained.id.toString()) && row.canDelete));
        assertFalse(
            snapshot.rows.stream()
                .anyMatch(row -> row.network.equals(foreign.id.toString())));
        WirelessSnapshot search = container.handle(new WirelessRequest(0, WirelessRequest.LIST, 20, "其他", "", 0, ""));
        assertEquals(0, search.total);
        assertEquals(0, search.page);
        WirelessSnapshot catalog = container.handle(new WirelessRequest(0, WirelessRequest.CATALOG, 0, "", "", 0, ""));
        assertTrue(catalog.catalog);
        assertEquals(3, catalog.total);
        assertFalse(
            catalog.rows.stream()
                .anyMatch(row -> row.network.equals(foreign.id.toString())));
        TileWirelessEnergyReceiver receiver = receiver(3);
        WirelessSnapshot deviceList = new ContainerWireless(teammate, receiver)
            .handle(request(WirelessRequest.LIST, "", 0, ""));
        assertTrue(
            deviceList.rows.stream()
                .anyMatch(row -> row.network.equals(foreign.id.toString())));
        assertEquals(
            "network_mismatch",
            container.handle(request(WirelessRequest.JOIN, foreign.id.toString(), 0, "")).error);
        assertEquals(entry.id, point.network());
    }

    @Test
    public void sharingLastPointThroughGuiMigratesDevicesWithoutChangingBinderOrEnergySource() throws Exception {
        NetworkDirectory.Entry replacement = data.directory()
            .create(placer.getUniqueID());
        point(1, replacement.id, placer, main);
        TileWirelessEnergyReceiver receiver = receiver(3);
        WirelessBinding binding = receiver.wirelessState()
            .binding();
        assertTrue(binding.bind(entry.id, teammate));
        WirelessRuntime.register(binding);
        binding.tick(new WirelessChannels(), 20);
        assertSame(main.energy, binding.energySource());
        Object source = field(WirelessBinding.class, "targetPoint").get(binding);
        WirelessSnapshot shared = new ContainerWireless(teammate, point)
            .handle(request(WirelessRequest.JOIN, replacement.id.toString(), 0, ""));
        assertEquals("", shared.error);
        assertEquals(replacement.id, binding.network());
        assertSame(source, field(WirelessBinding.class, "targetPoint").get(binding));
        assertSame(main.energy, binding.energySource());
        NBTTagCompound tag = new NBTTagCompound();
        binding.save(tag);
        assertEquals(
            teammate.getUniqueID()
                .toString(),
            tag.getCompoundTag("factoryWireless")
                .getString("boundBy"));
        assertEquals(
            playerId(teammate),
            tag.getCompoundTag("factoryWireless")
                .getInteger("playerId"));
        assertNotNull(
            data.directory()
                .get(entry.id));
        assertEquals(
            0,
            data.directory()
                .pointCount(entry.id));
        assertEquals(
            2,
            data.directory()
                .pointCount(replacement.id));
    }

    @Test
    public void catalogPagesHaveStableBoundariesAndRecheckPermissionsBeforeSendingRows() throws Exception {
        for (int i = 0; i < 128; i++) data.directory()
            .create(placer.getUniqueID());
        NetworkDirectory.Entry remote = data.directory()
            .create(placer.getUniqueID());
        FakeGrid remoteGrid = new FakeGrid();
        point(1, remote.id, placer, remoteGrid);
        TileWirelessEnergyReceiver receiver = receiver(3);
        ContainerWireless container = new ContainerWireless(teammate, receiver);
        WirelessSnapshot first = container.handle(new WirelessRequest(0, WirelessRequest.CATALOG, 0, "", "", 0, ""));
        assertEquals(130, first.total);
        assertEquals(128, first.rows.size());
        remoteGrid.secure();
        // A newly allocated number belongs to the next refresh, so it cannot shift this refresh's pages.
        data.directory()
            .create(placer.getUniqueID());
        WirelessSnapshot second = container.handle(new WirelessRequest(0, WirelessRequest.CATALOG, 1, "", "", 0, ""));
        assertEquals(130, second.total);
        assertEquals(1, second.rows.size());
        assertEquals(129, second.rows.get(0).number);
        assertFalse(
            second.rows.stream()
                .anyMatch(row -> row.network.equals(remote.id.toString())));
        WirelessSnapshot refreshed = container
            .handle(new WirelessRequest(0, WirelessRequest.CATALOG, 0, "", "", 0, ""));
        assertEquals(130, refreshed.total);
    }

    @Test
    public void memoryCardShareAlsoMigratesDevicesAndRefreshesOldCardsToTheNewName() throws Exception {
        NetworkDirectory.Entry replacement = data.directory()
            .create(placer.getUniqueID());
        data.directory()
            .rename(replacement.id, 42, "共用中文网络");
        replacement = data.directory()
            .get(replacement.id);
        point(1, replacement.id, placer, main);
        TileWirelessEnergyReceiver receiver = receiver(3);
        WirelessBinding binding = receiver.wirelessState()
            .binding();
        assertTrue(binding.bind(entry.id, teammate));
        WirelessRuntime.register(binding);
        MemoryCard card = new MemoryCard();
        ItemStack stack = new ItemStack(ToolBagTestItems.register(card));
        card.setMemoryCardContents(
            stack,
            WirelessCardData.SETTINGS,
            WirelessCardData.save(data.worldId(), replacement));
        teammate.inventory.setInventorySlotContents(0, stack);
        WirelessMemoryCards.interact(teammate, point, null);
        assertEquals(MemoryCardMessages.SETTINGS_LOADED, card.message);
        assertEquals(replacement.id, binding.network());
        card.setMemoryCardContents(stack, WirelessCardData.SETTINGS, WirelessCardData.save(data.worldId(), entry));
        assertEquals(
            replacement.id,
            WirelessMemoryCards.readNetwork(stack, data, item -> WirelessRuntime.visible(item, teammate)));
        WirelessMemoryCards.refreshInventory(teammate);
        assertEquals(
            replacement.id.toString(),
            card.getData(stack)
                .getString("network"));
        assertEquals(
            42,
            card.getData(stack)
                .getInteger("number"));
        assertEquals(
            "共用中文网络",
            card.getData(stack)
                .getString("name"));
        main.secure();
        assertFalse(WirelessRuntime.visible(entry, teammate));
        assertNull(WirelessMemoryCards.readNetwork(stack, data, item -> WirelessRuntime.visible(item, teammate)));
    }

    @Test
    public void unloadedDeviceMigratesAfterReloadAndOldNumberDeletionWithoutLoadingChunks() throws Exception {
        TileWirelessEnergyReceiver receiver = receiver(3);
        WirelessBinding binding = receiver.wirelessState()
            .binding();
        assertTrue(binding.bind(entry.id, teammate));
        NBTTagCompound previous = new NBTTagCompound();
        binding.save(previous);
        world.tiles.remove(3);
        NetworkDirectory.Entry replacement = data.directory()
            .create(placer.getUniqueID());
        point(1, replacement.id, placer, main);
        assertTrue(point.restore(replacement.id, teammate));
        assertTrue(
            data.directory()
                .delete(entry.id));
        NBTTagCompound directory = new NBTTagCompound();
        data.writeToNBT(directory);
        data.readFromNBT(directory);
        dev.gtnh.factoryautomation.blueprint.BlueprintState
            .verifyBinding(previous.getCompoundTag("factoryWireless"), teammate);
        binding.load(previous);
        world.tiles.put(3, receiver);
        binding.tick(new WirelessChannels(), 40);
        assertEquals(replacement.id, binding.network());
        assertSame(main.energy, binding.energySource());
        NBTTagCompound anotherWorld = (NBTTagCompound) previous.copy();
        anotherWorld.getCompoundTag("factoryWireless")
            .setString(
                "world",
                UUID.randomUUID()
                    .toString());
        binding.load(anotherWorld);
        binding.tick(new WirelessChannels(), 60);
        assertEquals(entry.id, binding.network());
        assertEquals("missing", binding.status());
    }

    @Test
    public void sharingOneOfSeveralOldPointsOnlyMovesDevicesAttachedToThatPoint() throws Exception {
        TileNetworkAccessPoint staying = point(1, entry.id, placer, main);
        NetworkDirectory.Entry replacement = data.directory()
            .create(placer.getUniqueID());
        point(2, replacement.id, placer, main);
        WirelessBinding moved = connectedBinding(3, point);
        WirelessBinding kept = connectedBinding(4, staying);
        Object connection = field(WirelessBinding.class, "connection").get(moved);
        assertTrue(point.restore(replacement.id, teammate));
        assertEquals(replacement.id, moved.network());
        assertSame(connection, field(WirelessBinding.class, "connection").get(moved));
        assertEquals(entry.id, kept.network());
        assertEquals(
            entry.id,
            data.directory()
                .resolve(entry.id));
        moved.tick(new WirelessChannels(), 20);
        assertSame(connection, field(WirelessBinding.class, "connection").get(moved));
        assertEquals(
            0,
            ((FakeProxy) moved.endpoint()
                .proxy()).destroyed);
    }

    @Test
    public void remainingUnloadedPointPreventsRedirectingAllOldBindings() throws Exception {
        TileNetworkAccessPoint unloaded = point(1, entry.id, placer, main);
        WirelessRuntime.remove(unloaded);
        world.tiles.remove(1);
        NetworkDirectory.Entry replacement = data.directory()
            .create(placer.getUniqueID());
        point(2, replacement.id, placer, main);
        assertTrue(point.restore(replacement.id, teammate));
        assertEquals(
            entry.id,
            data.directory()
                .resolve(entry.id));
        assertEquals(
            1,
            data.directory()
                .pointCount(entry.id));
    }

    @Test
    public void deniedShareLeavesDirectoryAndDevicesBoundToTheirOriginalNumber() throws Exception {
        WirelessBinding binding = connectedBinding(3, point);
        NetworkDirectory.Entry replacement = data.directory()
            .create(placer.getUniqueID());
        point(1, replacement.id, placer, main);
        main.secure();
        assertFalse(point.restore(replacement.id, teammate));
        assertEquals(entry.id, point.network());
        assertEquals(entry.id, binding.network());
        assertEquals(
            entry.id,
            data.directory()
                .resolve(entry.id));
    }

    private TileWirelessEnergyReceiver receiver(int x) throws Exception {
        TileWirelessEnergyReceiver receiver = new TileWirelessEnergyReceiver();
        receiver.setWorldObj(world);
        receiver.xCoord = x;
        world.tiles.put(x, receiver);
        field(AENetworkTile.class, "gridProxy").set(receiver, new FakeProxy(new FakeGrid(), playerId(placer)));
        field(WirelessAEState.class, "owner").set(receiver.wirelessState(), placer.getUniqueID());
        return receiver;
    }

    private WirelessBinding connectedBinding(int x, TileNetworkAccessPoint targetPoint) throws Exception {
        TileEntity tile = new TileEntity();
        tile.setWorldObj(world);
        tile.xCoord = x;
        world.tiles.put(x, tile);
        FakeProxy proxy = new FakeProxy(main, playerId(teammate));
        WirelessEndpoint endpoint = new WirelessEndpoint() {

            public TileEntity tile() {
                return tile;
            }

            public AENetworkProxy proxy() {
                return proxy;
            }

            public UUID owner() {
                return placer.getUniqueID();
            }

            public boolean loaded() {
                return WirelessRuntime.loaded(tile);
            }

            public void openGui(EntityPlayer player) {}
        };
        WirelessBinding binding = new WirelessBinding(endpoint);
        NBTTagCompound saved = new NBTTagCompound();
        NBTTagCompound settings = new NBTTagCompound();
        settings.setString(
            "network",
            targetPoint.network()
                .toString());
        settings.setString(
            "world",
            data.worldId()
                .toString());
        settings.setString(
            "boundBy",
            teammate.getUniqueID()
                .toString());
        settings.setInteger("playerId", playerId(teammate));
        saved.setTag("factoryWireless", settings);
        binding.load(saved);
        field(WirelessBinding.class, "connection").set(binding, proxy.connections.get(0));
        field(WirelessBinding.class, "source").set(binding, proxy.getNode());
        field(WirelessBinding.class, "target").set(
            binding,
            targetPoint.getProxy()
                .getNode());
        field(WirelessBinding.class, "targetPoint").set(binding, targetPoint);
        WirelessRuntime.register(binding);
        return binding;
    }

    private EntityPlayerMP player(String name) throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        for (Field field : EntityPlayer.class.getDeclaredFields()) {
            if (field.getType() == GameProfile.class) {
                field.setAccessible(true);
                field.set(player, new GameProfile(player.getUniqueID(), name));
            }
        }
        player.worldObj = world;
        player.posX = player.posY = player.posZ = 0.5;
        // Only entity flags are needed; constructing an EntityPlayer would bootstrap all vanilla recipes.
        net.minecraft.entity.DataWatcher watcher = new net.minecraft.entity.DataWatcher(player);
        watcher.addObject(0, (byte) 0);
        field(net.minecraft.entity.Entity.class, "dataWatcher").set(player, watcher);
        return player;
    }

    private int playerId(EntityPlayer player) {
        return WorldData.instance()
            .playerData()
            .getPlayerID(player.getGameProfile());
    }

    private TileNetworkAccessPoint point(int x, UUID network, EntityPlayer owner, FakeGrid grid) throws Exception {
        TileNetworkAccessPoint point = allocate(TileNetworkAccessPoint.class);
        point.setWorldObj(world);
        point.xCoord = x;
        field(TileNetworkAccessPoint.class, "network").set(point, network);
        field(TileNetworkAccessPoint.class, "world").set(point, data.worldId());
        field(TileNetworkAccessPoint.class, "owner").set(point, owner.getUniqueID());
        field(TileNetworkAccessPoint.class, "ready").setBoolean(point, true);
        field(TileNetworkAccessPoint.class, "ticks").setInt(point, 19);
        field(TileNetworkAccessPoint.class, "color").set(point, AEColor.Transparent);
        field(TileNetworkAccessPoint.class, "proxy").set(point, new FakeProxy(grid, playerId(owner)));
        world.tiles.put(x, point);
        if (network != null) WirelessRuntime.register(point);
        return point;
    }

    private static WirelessRequest request(int action, String network, int number, String name) {
        return new WirelessRequest(0, action, 0, "", network, number, name);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field(unsafe, "theUnsafe").get(null), type));
    }

    private interface Invocation {

        Object call(String method, Object[] args) throws Exception;
    }

    private static <T> T proxy(Class<T> type, Invocation invocation) {
        return type.cast(
            Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[] { type },
                (proxy, method, args) -> invocation.call(method.getName(), args)));
    }

    private static final class FakeGrid {

        private final SecurityCache security = new SecurityCache(null);
        private final IEnergyGrid energy = new EnergyGridCache(null);
        private final Map<Integer, EnumSet<SecurityPermissions>> permissions;
        private final IPathingGrid pathing = proxy(IPathingGrid.class, (method, args) -> switch (method) {
            case "isNetworkBooting" -> false;
            case "getControllerState" -> ControllerState.NO_CONTROLLER;
            default -> throw new AssertionError(method);
        });
        private final IGrid grid = proxy(IGrid.class, (method, args) -> {
            if (method.equals("getCache")) {
                if (args[0] == IPathingGrid.class) return pathing;
                if (args[0] == IEnergyGrid.class) return energy;
                if (args[0] == ISecurityGrid.class) return security;
            }
            throw new AssertionError(method);
        });

        @SuppressWarnings("unchecked")
        private FakeGrid() throws Exception {
            permissions = (Map<Integer, EnumSet<SecurityPermissions>>) field(SecurityCache.class, "playerPerms")
                .get(security);
            field(SecurityCache.class, "startupTicks").setInt(security, 20);
        }

        @SuppressWarnings("unchecked")
        private void secure() throws Exception {
            List<ISecurityProvider> providers = (List<ISecurityProvider>) field(SecurityCache.class, "securityProvider")
                .get(security);
            providers.add(proxy(ISecurityProvider.class, (method, args) -> {
                if (method.equals("isSecurityEnabled")) return true;
                throw new AssertionError(method);
            }));
        }
    }

    private static final class FakeProxy extends AENetworkProxy {

        private final FakeGrid grid;
        private int playerId;
        private final IGridNode node;
        private int destroyed;
        private final List<IGridConnection> connections = new ArrayList<>(
            Collections.singletonList(proxy(IGridConnection.class, (method, args) -> {
                if (method.equals("destroy")) {
                    destroyed++;
                    return null;
                }
                throw new AssertionError(method);
            })));

        private FakeProxy(FakeGrid grid, int playerId) {
            super(null, "test", null, true);
            this.grid = grid;
            this.playerId = playerId;
            node = proxy(IGridNode.class, (method, args) -> switch (method) {
                case "getGrid" -> grid.grid;
                case "getPlayerID" -> this.playerId;
                case "setPlayerID" -> {
                    this.playerId = (int) args[0];
                    yield null;
                }
                case "getConnections" -> new ReadOnlyCollection<>(connections);
                case "isActive" -> false;
                case "updateState" -> null;
                default -> throw new AssertionError(method);
            });
        }

        @Override
        public IGridNode getNode() {
            return node;
        }

        @Override
        public ISecurityGrid getSecurity() {
            return grid.security;
        }

        @Override
        public void onReady() {}

        @Override
        public boolean isPowered() {
            return false;
        }
    }

    private static final class MemoryCard extends Item implements IMemoryCard {

        private MemoryCardMessages message;

        @Override
        public void setMemoryCardContents(ItemStack stack, String settings, NBTTagCompound tag) {
            tag.setString("settings", settings);
            stack.setTagCompound(tag);
        }

        @Override
        public String getSettingsName(ItemStack stack) {
            return getData(stack).getString("settings");
        }

        @Override
        public NBTTagCompound getData(ItemStack stack) {
            return stack.hasTagCompound() ? stack.getTagCompound() : new NBTTagCompound();
        }

        @Override
        public void notifyUser(EntityPlayer player, MemoryCardMessages message) {
            this.message = message;
        }
    }

    private static final class TestWorld extends WorldServer {

        private Map<Integer, TileEntity> tiles;

        private TestWorld() {
            super(null, null, "test", 0, (WorldSettings) null, new Profiler());
        }

        @Override
        public boolean blockExists(int x, int y, int z) {
            return tiles.containsKey(x);
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return tiles.get(x);
        }

        @Override
        public long getTotalWorldTime() {
            return 0;
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            return 0;
        }

        @Override
        public net.minecraft.block.Block getBlock(int x, int y, int z) {
            return net.minecraft.init.Blocks.air;
        }

        @Override
        public void markTileEntityChunkModified(int x, int y, int z, TileEntity tile) {}

        @Override
        public void markBlockForUpdate(int x, int y, int z) {}
    }
}
