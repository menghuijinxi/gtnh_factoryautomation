package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.profiler.Profiler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedPlayerList;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.google.gson.JsonArray;
import com.mojang.authlib.GameProfile;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.pathing.IPathingGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.ISecurityProvider;
import appeng.core.worlddata.IWorldData;
import appeng.core.worlddata.IWorldPlayerData;
import appeng.core.worlddata.WorldData;
import appeng.me.cache.SecurityCache;
import appeng.me.helpers.AENetworkProxy;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebPlatform;
import dev.gtnh.portprobe.api.web.WebPlayers;
import dev.gtnh.portprobe.api.web.WebUser;

/** Exercise the device directory against AE's actual security cache, without opening a server or save. */
public class AeWebAccessTest {

    private MinecraftServer previousServer;
    private IWorldData previousData;
    private WebPlatform.TeamProvider previousTeams;
    private TestWorld world;
    private EntityPlayerMP owner, teammate;
    private WebUser user, other;
    private final Map<UUID, Integer> playerIds = new HashMap<>();
    private final AeWebServer web = new AeWebServer();
    private SecurityCache security;
    private Map<Integer, EnumSet<SecurityPermissions>> permissions;
    private List<ISecurityProvider> providers;
    private IGrid grid;
    private TileWebInterface tile;
    private boolean active = true, booting, securityEnabled = true, powered = true, channel = true;

    @BeforeClass
    public static void initializeVanilla() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
    }

    @Before
    @SuppressWarnings("unchecked")
    public void setup() throws Exception {
        previousServer = MinecraftServer.getServer();
        previousData = (IWorldData) field(WorldData.class, "instance").get(null);
        previousTeams = (WebPlatform.TeamProvider) field(WebPlatform.class, "teams").get(null);
        AeWebServer.tiles.clear();
        WebPlayers.clear();
        WebPlatform.registerTeams(null);
        world = allocate(TestWorld.class);
        world.tiles = new HashMap<>();
        field(World.class, "provider").set(world, new WorldProviderSurface());
        owner = player("owner");
        teammate = player("teammate");
        user = new WebUser(owner.getUniqueID(), "owner");
        other = new WebUser(teammate.getUniqueID(), "teammate");
        DedicatedServer server = allocate(DedicatedServer.class);
        DedicatedPlayerList players = allocate(DedicatedPlayerList.class);
        field(ServerConfigurationManager.class, "playerEntityList")
            .set(players, new ArrayList<>(java.util.Arrays.asList(owner, teammate)));
        fieldOfType(MinecraftServer.class, ServerConfigurationManager.class).set(server, players);
        fieldOfType(MinecraftServer.class, MinecraftServer.class).set(null, server);
        IWorldPlayerData ids = proxy(IWorldPlayerData.class, (method, args) -> {
            if (method.equals("getPlayerID"))
                return playerIds.computeIfAbsent(((GameProfile) args[0]).getId(), id -> playerIds.size());
            throw new AssertionError(method);
        });
        field(WorldData.class, "instance").set(null, proxy(IWorldData.class, (method, args) -> {
            if (method.equals("playerData")) return ids;
            throw new AssertionError(method);
        }));
        security = new SecurityCache(null);
        field(SecurityCache.class, "startupTicks").setInt(security, 20);
        permissions = (Map<Integer, EnumSet<SecurityPermissions>>) field(SecurityCache.class, "playerPerms")
            .get(security);
        providers = (List<ISecurityProvider>) field(SecurityCache.class, "securityProvider").get(security);
        IPathingGrid pathing = proxy(IPathingGrid.class, (method, args) -> {
            if (method.equals("isNetworkBooting")) return booting;
            throw new AssertionError(method);
        });
        IEnergyGrid energy = proxy(IEnergyGrid.class, (method, args) -> {
            if (method.equals("isNetworkPowered")) return powered;
            throw new AssertionError(method);
        });
        grid = proxy(IGrid.class, (method, args) -> {
            if (method.equals("getCache")) {
                if (args[0] == ISecurityGrid.class) return security;
                if (args[0] == IPathingGrid.class) return pathing;
                if (args[0] == IEnergyGrid.class) return energy;
            }
            throw new AssertionError(method);
        });
        tile = attach(0);
    }

    @After
    public void cleanup() throws Exception {
        AeWebServer.tiles.clear();
        WebPlayers.clear();
        WebPlatform.registerTeams(previousTeams);
        field(WorldData.class, "instance").set(null, previousData);
        fieldOfType(MinecraftServer.class, MinecraftServer.class).set(null, previousServer);
    }

    @Test
    public void healthyNetworkWithoutSecurityTerminalIsListedForItsOwner() {
        assertFalse(security.isAvailable());
        JsonArray devices = web.devices(user);
        assertEquals(1, devices.size());
        assertEquals(
            tile.id.toString(),
            devices.get(0)
                .getAsJsonObject()
                .get("id")
                .getAsString());
        assertTrue(
            devices.get(0)
                .getAsJsonObject()
                .get("canCraft")
                .getAsBoolean());
        assertEquals(
            0,
            web.devices(other)
                .size());
        // Disabling the optional team filter leaves native AE permissions in effect.
        tile.teamOnly = false;
        assertEquals(
            1,
            web.devices(other)
                .size());
    }

    @Test
    public void teamMembershipAndAeReadPermissionAreBothRequired() {
        tile.team = "world:team";
        WebPlatform.registerTeams(new WebPlatform.TeamProvider() {

            public String team(UUID player) {
                return "world:team";
            }

            public boolean member(String team, UUID player) {
                return team.equals(team(player));
            }
        });
        assertEquals(
            1,
            web.devices(other)
                .size());
        secure();
        assertEquals(
            0,
            web.devices(other)
                .size());
        permissions.put(id(other), EnumSet.of(SecurityPermissions.EXTRACT));
        JsonArray devices = web.devices(other);
        assertEquals(1, devices.size());
        assertFalse(
            devices.get(0)
                .getAsJsonObject()
                .get("canCraft")
                .getAsBoolean());
        assertFalse(
            devices.get(0)
                .getAsJsonObject()
                .get("canEdit")
                .getAsBoolean());
        tile.team = "world:different-team";
        assertEquals(
            0,
            web.devices(other)
                .size());
    }

    @Test
    public void revokingAeReadPermissionImmediatelyHidesDeviceAndRejectsItsOldId() {
        secure();
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT, SecurityPermissions.CRAFT));
        assertEquals(
            1,
            web.devices(user)
                .size());
        assertSame(tile, AeWebServer.require(user, tile.id.toString(), SecurityPermissions.CRAFT));
        permissions.remove(id(user));
        assertEquals(
            0,
            web.devices(user)
                .size());
        try {
            AeWebServer.require(user, tile.id.toString(), SecurityPermissions.EXTRACT);
            fail("A stale device ID bypassed revoked AE access");
        } catch (WebFailure expected) {
            assertEquals("forbidden", expected.getMessage());
        }
    }

    @Test
    public void inactiveBootingDisabledAndUnloadedInterfacesAreHidden() {
        assertEquals(
            1,
            web.devices(user)
                .size());
        active = false;
        assertEquals(
            0,
            web.devices(user)
                .size());
        active = true;
        booting = true;
        assertEquals(
            0,
            web.devices(user)
                .size());
        booting = false;
        tile.enabled = false;
        assertEquals(
            0,
            web.devices(user)
                .size());
        tile.enabled = true;
        world.tiles.remove(0);
        assertEquals(
            0,
            web.devices(user)
                .size());
    }

    @Test
    public void securityStartupDisabledTerminalAndConflictingTerminalsFailClosed() throws Exception {
        field(SecurityCache.class, "startupTicks").setInt(security, 19);
        assertEquals(
            0,
            web.devices(user)
                .size());
        field(SecurityCache.class, "startupTicks").setInt(security, 20);
        secure();
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT));
        assertEquals(
            1,
            web.devices(user)
                .size());
        securityEnabled = false;
        assertEquals(
            0,
            web.devices(user)
                .size());
        securityEnabled = true;
        secure();
        assertEquals(
            0,
            web.devices(user)
                .size());
    }

    @Test
    public void twoInterfacesOnTheSamePhysicalNetworkProduceOneDirectoryEntry() throws Exception {
        attach(1);
        assertEquals(
            1,
            web.devices(user)
                .size());
    }

    @Test
    public void diagnosticSeparatesPowerChannelPermissionAndTeamFailures() {
        assertEquals(
            0,
            web.diagnostics(user)
                .size());
        active = powered = false;
        assertDiagnostic("no_power");
        powered = true;
        channel = false;
        assertDiagnostic("no_channel");
        channel = true;
        assertDiagnostic("inactive");
        active = true;
        tile.team = "stale-team";
        assertDiagnostic("team_denied");
        tile.team = "";
        secure();
        assertDiagnostic("read_denied");
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT));
        assertEquals(
            0,
            web.diagnostics(user)
                .size());
    }

    @Test
    public void diagnosticsNeverDiscloseSomeoneElsesDeniedInterfaceEvenWithTeamFilterDisabled() {
        tile.teamOnly = false;
        secure();
        assertEquals(
            0,
            web.devices(other)
                .size());
        assertEquals(
            0,
            web.diagnostics(other)
                .size());
        assertDiagnostic("read_denied");
    }

    private void assertDiagnostic(String status) {
        JsonArray diagnostics = web.diagnostics(user);
        assertEquals(1, diagnostics.size());
        assertEquals(
            status,
            diagnostics.get(0)
                .getAsJsonObject()
                .get("status")
                .getAsString());
        assertEquals(
            0,
            web.devices(user)
                .size());
    }

    private void secure() {
        providers.add(proxy(ISecurityProvider.class, (method, args) -> {
            if (method.equals("isSecurityEnabled")) return securityEnabled;
            throw new AssertionError(method);
        }));
    }

    private int id(WebUser user) {
        return WorldData.instance()
            .playerData()
            .getPlayerID(new GameProfile(user.uuid, user.name));
    }

    private EntityPlayerMP player(String name) throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        for (Field field : EntityPlayer.class.getDeclaredFields()) if (field.getType() == GameProfile.class) {
            field.setAccessible(true);
            field.set(player, new GameProfile(player.getUniqueID(), name));
        }
        player.worldObj = world;
        return player;
    }

    private TileWebInterface attach(int x) throws Exception {
        TileWebInterface result = allocate(TileWebInterface.class);
        result.setWorldObj(world);
        result.xCoord = x;
        result.id = UUID.randomUUID();
        result.owner = owner.getUniqueID();
        result.team = "";
        result.label = "ME 网页接口";
        result.teamOnly = result.enabled = true;
        IGridNode node = proxy(IGridNode.class, (method, args) -> {
            if (method.equals("isActive")) return active;
            if (method.equals("getGrid")) return grid;
            if (method.equals("meetsChannelRequirements")) return channel;
            throw new AssertionError(method);
        });
        field(TileWebInterface.class, "proxy").set(result, new AENetworkProxy(null, "test", null, true) {

            @Override
            public IGridNode getNode() {
                return node;
            }

            @Override
            public IGrid getGrid() {
                return grid;
            }
        });
        world.tiles.put(x, result);
        AeWebServer.bridge("attach", result, null);
        return result;
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Field fieldOfType(Class<?> type, Class<?> valueType) throws Exception {
        for (Field field : type.getDeclaredFields()) if (field.getType() == valueType) {
            field.setAccessible(true);
            return field;
        }
        throw new NoSuchFieldException(valueType.getName());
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

    private static final class TestWorld extends WorldServer {

        private Map<Integer, TileEntity> tiles;

        private TestWorld() {
            super(null, null, "test", 0, (WorldSettings) null, new Profiler());
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return tiles.get(x);
        }
    }
}
