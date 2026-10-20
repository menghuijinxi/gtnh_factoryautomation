package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.pathing.IPathingGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.ISecurityProvider;
import appeng.api.storage.data.IAEStack;
import appeng.core.worlddata.IWorldData;
import appeng.core.worlddata.IWorldPlayerData;
import appeng.core.worlddata.WorldData;
import appeng.crafting.CraftingLink;
import appeng.me.cache.SecurityCache;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.helpers.AENetworkProxy;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebOrders;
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
    private final Set<ICraftingCPU> cpus = new LinkedHashSet<>();
    private boolean active = true, booting, securityEnabled = true, powered = true, channel = true;
    private int submissions;
    private final UUID gridId = UUID.randomUUID();

    @org.junit.Rule
    public org.junit.rules.TemporaryFolder orderDirectory = new org.junit.rules.TemporaryFolder();

    @BeforeClass
    public static void initializeVanilla() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @org.junit.AfterClass
    public static void restoreVanilla() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    @Before
    @SuppressWarnings("unchecked")
    public void setup() throws Exception {
        previousServer = MinecraftServer.getServer();
        previousData = (IWorldData) field(WorldData.class, "instance").get(null);
        previousTeams = (WebPlatform.TeamProvider) field(WebPlatform.class, "teams").get(null);
        AeWebServer.tiles.clear();
        AeWebOrders.clear();
        cpus.clear();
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
        ICraftingGrid crafting = proxy(ICraftingGrid.class, (method, args) -> {
            if (method.equals("getCpus")) return com.google.common.collect.ImmutableSet.copyOf(cpus);
            if (method.equals("submitJob")) {
                submissions++;
                ControlCpu cpu = (ControlCpu) args[2];
                IAEStack<?> output = ((ICraftingJob<?>) args[0]).getOutput();
                if (!cpu.busy) {
                    cpu.begin(
                        UUID.randomUUID()
                            .toString());
                    cpu.output = output.copy();
                } else cpu.output.setStackSize(cpu.output.getStackSize() + output.getStackSize());
                return cpu.getLastCraftingLink();
            }
            throw new AssertionError(method);
        });
        grid = proxy(IGrid.class, (method, args) -> {
            if (method.equals("getId")) return gridId;
            if (method.equals("getMachinesClasses"))
                return proxy(appeng.api.util.IReadOnlyCollection.class, (name, values) -> {
                    if (name.equals("iterator")) return java.util.Collections.emptyList()
                        .iterator();
                    throw new AssertionError(name);
                });
            if (method.equals("getCache")) {
                if (args[0] == ISecurityGrid.class) return security;
                if (args[0] == IPathingGrid.class) return pathing;
                if (args[0] == IEnergyGrid.class) return energy;
                if (args[0] == ICraftingGrid.class) return crafting;
            }
            throw new AssertionError(method);
        });
        tile = attach(0);
    }

    @After
    public void cleanup() throws Exception {
        WebOrders.close();
        AeWebServer.tiles.clear();
        AeWebOrders.clear();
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
    public void adjacentNetworkDiscoveryRespectsExplicitWebRestrictionsAndNativeReadPermission() throws Exception {
        assertTrue(AeWebTransfers.discoverable(grid, tile, user));
        tile.enabled = false;
        assertFalse(AeWebTransfers.discoverable(grid, tile, user));
        tile.enabled = true;
        tile.team = "different-team";
        assertFalse(AeWebTransfers.discoverable(grid, tile, user));
        AeWebServer.tiles.clear();
        assertTrue(AeWebTransfers.discoverable(grid, tile, user));
        secure();
        assertFalse(AeWebTransfers.discoverable(grid, tile, user));
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT));
        assertTrue(AeWebTransfers.discoverable(grid, tile, user));
        field(SecurityCache.class, "startupTicks").setInt(security, 19);
        assertFalse(AeWebTransfers.discoverable(grid, tile, user));
        field(SecurityCache.class, "startupTicks").setInt(security, 20);
        secure();
        assertFalse(AeWebTransfers.discoverable(grid, tile, user));
    }

    @Test
    public void transferGraphUsesTheExistingReadPermissionAndRejectsOldAccessAfterRevocation() throws Exception {
        JsonObject input = new JsonObject();
        input.addProperty(
            "key",
            AeWebServer.describe(appeng.util.item.AEItemStack.create(ToolBagTestItems.ordinary(1)), 1)
                .get("key")
                .getAsString());
        JsonObject graph = web.view(user, tile.id.toString(), "transfers", input);
        assertEquals(
            1,
            graph.getAsJsonArray("nodes")
                .size());
        assertEquals(
            0,
            graph.getAsJsonArray("edges")
                .size());
        secure();
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT));
        assertEquals(
            1,
            web.view(user, tile.id.toString(), "transfers", input)
                .get("networkCount")
                .getAsInt());
        permissions.clear();
        try {
            web.view(user, tile.id.toString(), "transfers", input);
            fail("Revoked permissions must reject an old device id");
        } catch (WebFailure expected) {
            assertEquals("forbidden", expected.getMessage());
        }
    }

    @Test
    public void requesterConfigurationRequiresBuildAndCraftAndReadPermissions() throws Exception {
        secure();
        for (EnumSet<SecurityPermissions> allowed : java.util.Arrays.asList(
            EnumSet.of(SecurityPermissions.EXTRACT),
            EnumSet.of(SecurityPermissions.EXTRACT, SecurityPermissions.CRAFT),
            EnumSet.of(SecurityPermissions.EXTRACT, SecurityPermissions.BUILD),
            EnumSet.of(SecurityPermissions.BUILD, SecurityPermissions.CRAFT))) {
            permissions.put(id(user), allowed);
            assertRejected(new JsonObject(), "requester-update", "forbidden");
        }
        permissions.clear();
        try {
            web.view(user, tile.id.toString(), "requesters", new JsonObject());
            fail("A revoked account must not read requester configuration");
        } catch (WebFailure expected) {
            assertEquals("forbidden", expected.getMessage());
        }
    }

    @Test
    public void patternAmountEditsRequireBuildAndInjectBeforeAccessingAnyProvider() throws Exception {
        secure();
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT, SecurityPermissions.CRAFT));
        assertRejected(new JsonObject(), "pattern-amount", "forbidden");
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT, SecurityPermissions.BUILD));
        assertRejected(new JsonObject(), "pattern-amount", "forbidden");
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

    @Test
    public void gameStartedOrderCanBeCancelledWithCraftPermissionRegardlessOfSubmittingPlayer() throws Exception {
        ControlCpu cpu = runningCpu("game-craft");
        secure();
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT, SecurityPermissions.CRAFT));
        JsonObject task = task();
        assertTrue(
            task.get("canControl")
                .getAsBoolean());
        assertEquals(
            "teammate",
            task.get("player")
                .getAsString());
        assertEquals(
            "game-craft",
            task.get("craftingId")
                .getAsString());
        JsonObject result = web.action(user, tile.id.toString(), "cancel", controlInput(task));
        assertEquals(
            "cancelled",
            result.get("status")
                .getAsString());
        assertEquals(1, cpu.cancellations);
        assertEquals(
            0,
            web.view(user, tile.id.toString(), "tasks", new JsonObject())
                .getAsJsonArray("tasks")
                .size());
    }

    @Test
    public void gameStartedOrderCanBePausedAndResumed() throws Exception {
        ControlCpu cpu = runningCpu("game-craft");
        JsonObject input = controlInput(task());
        assertEquals(
            "paused",
            web.action(user, tile.id.toString(), "pause", input)
                .get("status")
                .getAsString());
        assertTrue(cpu.isSuspended());
        assertEquals(
            "running",
            web.action(user, tile.id.toString(), "pause", input)
                .get("status")
                .getAsString());
        assertFalse(cpu.isSuspended());
        assertEquals(0, cpu.cancellations);
    }

    @Test
    public void readOnlyAePermissionDisablesControlAndRejectsDirectRequests() throws Exception {
        ControlCpu cpu = runningCpu("game-craft");
        secure();
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT));
        JsonObject task = task();
        assertFalse(
            task.get("canControl")
                .getAsBoolean());
        assertRejected(controlInput(task), "cancel", "forbidden");
        assertRejected(controlInput(task), "pause", "forbidden");
        assertEquals(0, cpu.cancellations);
        assertFalse(cpu.isSuspended());
    }

    @Test
    public void craftPermissionIsRecheckedAfterTaskWasDisplayed() throws Exception {
        ControlCpu cpu = runningCpu("game-craft");
        secure();
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT, SecurityPermissions.CRAFT));
        JsonObject input = controlInput(task());
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT));
        assertRejected(input, "cancel", "forbidden");
        assertEquals(0, cpu.cancellations);
    }

    @Test
    public void teamAccessIsRecheckedBeforeCancellingGameOrder() throws Exception {
        ControlCpu cpu = runningCpu("game-craft");
        JsonObject input = controlInput(task());
        tile.team = "different-team";
        assertRejected(input, "cancel", "forbidden");
        assertEquals(0, cpu.cancellations);
    }

    @Test
    public void reusedCpuRejectsStaleCancelAndPauseInsteadOfControllingNewTask() throws Exception {
        ControlCpu cpu = runningCpu("old-game-craft");
        JsonObject stale = controlInput(task());
        cpu.begin("new-game-craft");
        assertRejected(stale, "cancel", "task_changed");
        assertRejected(stale, "pause", "task_changed");
        assertEquals(0, cpu.cancellations);
        assertFalse(cpu.isSuspended());
        web.action(user, tile.id.toString(), "cancel", controlInput(task()));
        assertEquals(1, cpu.cancellations);
    }

    @Test
    public void finishedOrForeignCpuCannotBeControlledByOldTaskId() throws Exception {
        ControlCpu cpu = runningCpu("game-craft");
        JsonObject input = controlInput(task());
        cpu.busy = false;
        assertRejected(input, "cancel", "task_changed");
        cpu.busy = true;
        cpus.remove(cpu);
        assertRejected(input, "cancel", "cpu_unavailable");
        assertEquals(0, cpu.cancellations);
    }

    @Test
    public void missingOrForgedCraftIdDoesNotCancelCurrentTask() throws Exception {
        ControlCpu cpu = runningCpu("game-craft");
        JsonObject input = controlInput(task());
        input.remove("craftingId");
        assertRejected(input, "cancel", "task_changed");
        input.addProperty("craftingId", "different-craft");
        assertRejected(input, "cancel", "task_changed");
        assertEquals(0, cpu.cancellations);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void webOrderUsesSameNetworkControlPermissionAndStillUpdatesItsHistory() throws Exception {
        ControlCpu cpu = runningCpu("web-craft");
        AeWebOrders.Order order = new AeWebOrders.Order();
        order.data = new JsonObject();
        order.data.addProperty("id", "web-order");
        order.data.addProperty("owner", other.uuid.toString());
        order.data.addProperty("device", tile.id.toString());
        order.data.addProperty("status", "running");
        order.data.addProperty("link", "web-craft");
        order.plan = new AeWebOrders.Plan();
        order.plan.grid = grid;
        order.cpu = cpu;
        order.link = cpu.getLastCraftingLink();
        ((Map<String, AeWebOrders.Order>) field(AeWebOrders.class, "orders").get(null)).put("web-order", order);
        JsonObject row = task();
        assertEquals(
            "web-order",
            row.get("id")
                .getAsString());
        assertTrue(
            row.get("canControl")
                .getAsBoolean());
        web.action(user, tile.id.toString(), "cancel", controlInput(row));
        assertEquals("cancelled", AeWebOrders.value(order.data, "status"));
        assertNull(order.cpu);
        assertEquals(1, cpu.cancellations);
    }

    @Test
    public void webRequestsMergeIntoGameOrderOnceAndShareOneControllableTask() throws Exception {
        WebOrders.start(
            orderDirectory.getRoot()
                .toPath());
        ControlCpu cpu = runningCpu("game-craft");
        cpu.output = appeng.util.item.AEItemStack.create(ToolBagTestItems.ordinary(64));
        JsonObject first = submitInput(cpu, 32, "game-craft");
        JsonObject planQuery = new JsonObject();
        planQuery.add("id", first.get("plan"));
        JsonObject available = web.view(user, tile.id.toString(), "plan", planQuery)
            .getAsJsonArray("cpus")
            .get(0)
            .getAsJsonObject();
        assertTrue(
            available.get("eligible")
                .getAsBoolean());
        assertTrue(
            available.get("mergeable")
                .getAsBoolean());
        assertEquals("game-craft", AeWebOrders.value(available, "craftingId"));
        JsonObject accepted = web.action(user, tile.id.toString(), "submit", first);
        String root = AeWebOrders.value(accepted, "id");
        assertEquals("pending", AeWebOrders.value(accepted, "status"));
        assertEquals(0, submissions);
        finishIntent(root);
        assertEquals(1, submissions);
        assertEquals(96, cpu.output.getStackSize());
        JsonObject second = submitInput(cpu, 8, "game-craft");
        JsonObject addition = web.action(user, tile.id.toString(), "submit", second);
        String child = AeWebOrders.value(addition, "id");
        assertEquals(root, AeWebOrders.value(addition, "taskId"));
        finishIntent(child);
        web.action(user, tile.id.toString(), "submit", second);
        assertEquals("Retries must not submit another native job", 2, submissions);
        assertEquals(104, cpu.output.getStackSize());
        JsonObject tasks = web.view(user, tile.id.toString(), "tasks", new JsonObject());
        assertEquals(
            1,
            tasks.getAsJsonArray("tasks")
                .size());
        JsonObject merged = tasks.getAsJsonArray("tasks")
            .get(0)
            .getAsJsonObject();
        assertEquals(root, AeWebOrders.value(merged, "id"));
        assertEquals("104", AeWebOrders.value(merged.getAsJsonObject("output"), "count"));
        assertTrue(
            merged.get("merged")
                .getAsBoolean());
        web.action(user, tile.id.toString(), "pause", controlInput(merged));
        assertTrue(cpu.isSuspended());
        web.action(user, tile.id.toString(), "cancel", controlInput(task()));
        AeWebOrders.tick();
        assertEquals("cancelled", AeWebOrders.value(order(root).data, "status"));
        assertEquals("cancelled", AeWebOrders.value(order(child).data, "status"));
        assertEquals(1, cpu.cancellations);
    }

    @Test
    public void mergeIsRejectedIfCpuStartsAnotherJobBeforeDurableIntentIsApplied() throws Exception {
        WebOrders.start(
            orderDirectory.getRoot()
                .toPath());
        ControlCpu cpu = runningCpu("game-craft");
        cpu.output = appeng.util.item.AEItemStack.create(ToolBagTestItems.ordinary(64));
        JsonObject accepted = web.action(user, tile.id.toString(), "submit", submitInput(cpu, 16, "game-craft"));
        String id = AeWebOrders.value(accepted, "id");
        cpu.begin("replacement-craft");
        finishIntent(id);
        assertEquals(0, submissions);
        assertEquals(64, cpu.output.getStackSize());
        assertEquals("failed", AeWebOrders.value(order(id).data, "status"));
        assertEquals("task_changed", AeWebOrders.value(order(id).data, "error"));
    }

    @Test
    public void newOrderDoesNotBecomeAnUnconfirmedMergeDuringIntentWrite() throws Exception {
        WebOrders.start(
            orderDirectory.getRoot()
                .toPath());
        ControlCpu cpu = runningCpu("old-craft");
        cpu.output = appeng.util.item.AEItemStack.create(ToolBagTestItems.ordinary(64));
        cpu.busy = false;
        JsonObject accepted = web.action(user, tile.id.toString(), "submit", submitInput(cpu, 16, ""));
        String id = AeWebOrders.value(accepted, "id");
        cpu.begin("other-player-craft");
        finishIntent(id);
        assertEquals(0, submissions);
        assertEquals("task_changed", AeWebOrders.value(order(id).data, "error"));
    }

    @Test
    public void mergeRechecksPermissionAfterWritingIntent() throws Exception {
        WebOrders.start(
            orderDirectory.getRoot()
                .toPath());
        ControlCpu cpu = runningCpu("game-craft");
        cpu.output = appeng.util.item.AEItemStack.create(ToolBagTestItems.ordinary(64));
        JsonObject accepted = web.action(user, tile.id.toString(), "submit", submitInput(cpu, 16, "game-craft"));
        String id = AeWebOrders.value(accepted, "id");
        secure();
        permissions.put(id(user), EnumSet.of(SecurityPermissions.EXTRACT));
        finishIntent(id);
        assertEquals(0, submissions);
        assertEquals("forbidden", AeWebOrders.value(order(id).data, "error"));
    }

    @SuppressWarnings("unchecked")
    private JsonObject submitInput(ControlCpu cpu, int amount, String craftingId) throws Exception {
        IAEStack<?> output = cpu.output.copy()
            .setStackSize(amount);
        ICraftingJob<?> job = proxy(ICraftingJob.class, (method, args) -> switch (method) {
            case "getOutput" -> output;
            case "getByteTotal" -> 100L;
            case "supportsCPUCluster" -> true;
            case "isSimulation" -> false;
            default -> throw new AssertionError(method);
        });
        AeWebOrders.Plan plan = new AeWebOrders.Plan();
        plan.user = user;
        plan.device = tile.id.toString();
        plan.grid = grid;
        plan.job = job;
        plan.future = java.util.concurrent.CompletableFuture.completedFuture(job);
        plan.data = new JsonObject();
        plan.data.addProperty("status", "ready");
        plan.data.addProperty("bytes", "100");
        plan.data.add("output", AeWebServer.describe(output, amount));
        plan.data.add("materials", new JsonArray());
        plan.chain = new JsonObject();
        plan.chain.add("nodes", new JsonArray());
        plan.chain.add("edges", new JsonArray());
        ((Map<String, AeWebOrders.Plan>) field(AeWebOrders.class, "plans").get(null)).put(plan.id, plan);
        JsonObject input = new JsonObject();
        input.addProperty("plan", plan.id);
        input.addProperty("cpu", AeWebServer.cpuId(cpu));
        input.addProperty("craftingId", craftingId);
        input.addProperty(
            "requestId",
            UUID.randomUUID()
                .toString());
        return input;
    }

    @SuppressWarnings("unchecked")
    private AeWebOrders.Order order(String id) throws Exception {
        return ((Map<String, AeWebOrders.Order>) field(AeWebOrders.class, "orders").get(null)).get(id);
    }

    private void finishIntent(String id) throws Exception {
        order(id).durable.get(5, java.util.concurrent.TimeUnit.SECONDS);
        AeWebOrders.tick();
    }

    private JsonObject task() throws Exception {
        return web.view(user, tile.id.toString(), "tasks", new JsonObject())
            .getAsJsonArray("tasks")
            .get(0)
            .getAsJsonObject();
    }

    private JsonObject controlInput(JsonObject task) {
        JsonObject input = new JsonObject();
        input.add("id", task.get("id"));
        input.add("craftingId", task.get("craftingId"));
        return input;
    }

    private void assertRejected(JsonObject input, String action, String error) throws Exception {
        try {
            web.action(user, tile.id.toString(), action, input);
            fail("Unexpected control of current CPU task");
        } catch (WebFailure expected) {
            assertEquals(error, expected.getMessage());
        }
    }

    private ControlCpu runningCpu(String craftId) throws Exception {
        ControlCpu cpu = allocate(ControlCpu.class);
        field(CraftingCPUCluster.class, "craftCompleteListeners").set(cpu, new ArrayList<>());
        field(CraftingCPUCluster.class, "craftCancelListeners").set(cpu, new ArrayList<>());
        cpu.begin(craftId);
        cpus.add(cpu);
        return cpu;
    }

    private static final class ControlCpu extends CraftingCPUCluster {

        private boolean busy;
        private int cancellations;
        private IAEStack<?> output;

        private ControlCpu() {
            super(null, null);
        }

        void begin(String craftId) {
            net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
            tag.setString("CraftID", craftId);
            tag.setBoolean("standalone", true);
            tag.setBoolean("req", false);
            myLastLink = new CraftingLink(tag, this);
            busy = true;
        }

        @Override
        public boolean isBusy() {
            return busy;
        }

        @Override
        public String getName() {
            return "CPU 测试";
        }

        @Override
        public long getAvailableStorage() {
            return 1024;
        }

        @Override
        public int getCoProcessors() {
            return 1;
        }

        @Override
        public long getRemainingItemCount() {
            return 10;
        }

        @Override
        public long getStartItemCount() {
            return 20;
        }

        @Override
        public long getElapsedTime() {
            return 1;
        }

        @Override
        public String getSourcePlayer() {
            return "teammate";
        }

        @Override
        public IAEStack<?> getFinalMultiOutput() {
            return output;
        }

        @Override
        public void cancel() {
            myLastLink.cancel();
            myLastLink = null;
            busy = false;
            cancellations++;
        }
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

            @Override
            public ICraftingGrid getCrafting() {
                return grid.getCache(ICraftingGrid.class);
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
