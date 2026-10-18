package dev.gtnh.portprobe.machines;

import static org.junit.Assert.*;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import net.minecraft.entity.Entity;
import net.minecraft.profiler.Profiler;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import com.google.gson.JsonObject;

import dev.gtnh.portprobe.api.web.WebDeviceProvider;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebPlatform;
import dev.gtnh.portprobe.api.web.WebUser;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.metatileentity.IMetricsExporter;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.interfaces.tileentity.IMachineProgress;
import gregtech.common.covers.Cover;

public class GregTechWebMachinesTest {

    private final GregTechWebMachines provider = new GregTechWebMachines();
    private final UUID owner = UUID.randomUUID(), guest = UUID.randomUUID();
    private final WebUser user = new WebUser(owner, "owner");
    private Fixture fixture;

    @Before
    public void setup() throws Exception {
        GregTechWebMachines.clear();
        WebPlatform.registerTeams(null);
        fixture = new Fixture();
        fixture.attach("machine", owner, "", true);
    }

    @After
    public void cleanup() {
        GregTechWebMachines.clear();
        WebPlatform.registerTeams(null);
        WebPlatform.clear();
    }

    @Test
    public void readsNativeStateWithExactEnergyAndHidesMeaninglessProgress() throws Exception {
        JsonObject data = provider.view(user, "machine", "state", new JsonObject());
        assertEquals(
            "running",
            data.get("status")
                .getAsString());
        assertEquals(
            Long.toString(Long.MAX_VALUE),
            data.get("capacity")
                .getAsString());
        assertEquals(
            "40",
            data.get("progressTicks")
                .getAsString());
        assertEquals(
            "100",
            data.get("durationTicks")
                .getAsString());
        assertEquals(
            "原生信息：维护正常",
            data.getAsJsonArray("info")
                .get(0)
                .getAsString());
        assertEquals(
            "<script>native</script>",
            data.getAsJsonArray("info")
                .get(1)
                .getAsString());
        assertEquals(
            0,
            data.getAsJsonArray("items")
                .size());
        fixture.duration = 0;
        fixture.running = false;
        data = provider.view(user, "machine", "state", new JsonObject());
        assertEquals(
            "idle",
            data.get("status")
                .getAsString());
        assertFalse(data.has("progressTicks"));
        fixture.allowed = false;
        assertEquals("disabled", GregTechWebMachines.status(fixture.tile));
        fixture.shutdown = true;
        assertEquals("shutdown", GregTechWebMachines.status(fixture.tile));
        assertEquals(
            "缺少能量",
            provider.view(user, "machine", "state", new JsonObject())
                .get("shutdownReason")
                .getAsString());
    }

    @Test
    public void dedicatedServerReadsNativeInformationWithoutClientFormattingMethod() throws Exception {
        fixture.metrics = Arrays.asList("§0§A§l原生信息：维护正常§R", null, "§b§r", "<script>native</script>", "保留§x与末尾§");
        JsonObject data = serverProvider().view(user, "machine", "state", new JsonObject());
        assertEquals(
            "running",
            data.get("status")
                .getAsString());
        assertEquals(
            3,
            data.getAsJsonArray("info")
                .size());
        assertEquals(
            "原生信息：维护正常",
            data.getAsJsonArray("info")
                .get(0)
                .getAsString());
        assertEquals(
            "<script>native</script>",
            data.getAsJsonArray("info")
                .get(1)
                .getAsString());
        assertEquals(
            "保留§x与末尾§",
            data.getAsJsonArray("info")
                .get(2)
                .getAsString());
        assertFalse(data.has("infoUnavailable"));
    }

    @Test
    public void dedicatedServerReadsShutdownReasonWithoutClientFormattingMethod() throws Exception {
        fixture.shutdown = true;
        fixture.shutdownReason = "§C§L缺少能量§r";
        fixture.metrics = Collections.emptyList();
        WebDeviceProvider server = serverProvider();
        JsonObject data = server.view(user, "machine", "state", new JsonObject());
        assertEquals(
            "shutdown",
            data.get("status")
                .getAsString());
        assertEquals(
            "缺少能量",
            data.get("shutdownReason")
                .getAsString());
        assertFalse(data.has("infoUnavailable"));
        fixture.shutdownReason = null;
        assertFalse(
            server.view(user, "machine", "state", new JsonObject())
                .has("shutdownReason"));
    }

    private WebDeviceProvider serverProvider() throws Exception {
        String adapter = GregTechWebMachines.class.getName();
        String formatting = "net.minecraft.util.EnumChatFormatting";
        ClassLoader server = new ClassLoader(getClass().getClassLoader()) {

            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals(adapter) && !name.startsWith(adapter + "$") && !name.equals(formatting))
                    return super.loadClass(name, resolve);
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    try (InputStream input = getResourceAsStream(name.replace('.', '/') + ".class")) {
                        if (input == null) throw new ClassNotFoundException(name);
                        ClassWriter writer = new ClassWriter(0);
                        new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM5, writer) {

                            @Override
                            public MethodVisitor visitMethod(int access, String method, String descriptor,
                                String signature, String[] exceptions) {
                                // Forge strips this @SideOnly(CLIENT) method on a dedicated server.
                                if (name.equals(formatting) && method.equals("getTextWithoutFormattingCodes"))
                                    return null;
                                return super.visitMethod(access, method, descriptor, signature, exceptions);
                            }
                        }, 0);
                        byte[] bytes = writer.toByteArray();
                        loaded = defineClass(name, bytes, 0, bytes.length);
                    } catch (IOException failure) {
                        throw new ClassNotFoundException(name, failure);
                    }
                }
                if (resolve) resolveClass(loaded);
                return loaded;
            }
        };
        assertThrows(
            NoSuchMethodException.class,
            () -> server.loadClass(formatting)
                .getDeclaredMethod("getTextWithoutFormattingCodes", String.class));
        Class<?> type = server.loadClass(adapter);
        WebDeviceProvider provider = (WebDeviceProvider) type.getDeclaredConstructor()
            .newInstance();
        type.getMethod("bridge", String.class, Object.class)
            .invoke(
                null,
                "attach",
                new Object[] { "machine", owner, "", fixture.tile, ForgeDirection.NORTH, fixture.cover, true, "" });
        return provider;
    }

    @Test
    public void filtersByPinyinCoordinatesAndStatusBeforePagination() {
        JsonObject query = new JsonObject();
        query.addProperty("q", "fanyingfu");
        assertEquals(
            1,
            provider.overview(user, query)
                .get("total")
                .getAsInt());
        query.addProperty("q", "12, 64");
        assertEquals(
            1,
            provider.overview(user, query)
                .get("total")
                .getAsInt());
        query.addProperty("filter", "idle");
        assertEquals(
            0,
            provider.overview(user, query)
                .get("total")
                .getAsInt());
        query.addProperty("filter", "running");
        query.addProperty("offset", 1);
        JsonObject result = provider.overview(user, query);
        assertEquals(
            1,
            result.get("total")
                .getAsInt());
        assertEquals(
            0,
            result.getAsJsonArray("machines")
                .size());
    }

    @Test
    public void ownerTeamAndDisablingAreRecheckedForEveryRead() throws Exception {
        WebUser stranger = new WebUser(guest, "guest");
        assertEquals(
            0,
            provider.devices(stranger)
                .size());
        forbidden(stranger);
        boolean[] member = { true };
        WebPlatform.registerTeams(new WebPlatform.TeamProvider() {

            public String team(UUID player) {
                return "team";
            }

            public boolean member(String team, UUID player) {
                return member[0];
            }
        });
        fixture.attach("machine", owner, "team", true);
        assertEquals(
            1,
            provider.devices(stranger)
                .size());
        provider.view(stranger, "machine", "state", new JsonObject());
        member[0] = false;
        forbidden(stranger);
        fixture.attach("machine", owner, "", false);
        assertEquals(
            0,
            provider.overview(user, new JsonObject())
                .get("total")
                .getAsInt());
        forbidden(user);
    }

    @Test
    public void unloadReplacementAndLateDetachCannotExposeOrRemoveAnotherCover() throws Exception {
        Fixture copy = new Fixture();
        String newId = copy.attach("machine", owner, "", true);
        assertNotEquals("machine", newId);
        GregTechWebMachines.bridge("detach", new Object[] { newId, fixture.cover });
        assertEquals(
            2,
            provider.devices(user)
                .size());
        fixture.world.loaded = false;
        assertEquals(
            1,
            provider.devices(user)
                .size());
        forbidden(user);
        copy.cover = allocate(Cover.class);
        assertEquals(
            0,
            provider.devices(user)
                .size());
        assertEquals(0, fixture.world.loads);
    }

    @Test
    public void overviewRunsOnPlatformQueueWithSessionRevalidationAndActionsStayReadOnly() throws Exception {
        // A unique type keeps this test independent of other registered fixture providers.
        String type = "test:machine_" + owner.toString()
            .replace("-", "");
        WebPlatform.register(new dev.gtnh.portprobe.api.web.WebDeviceProvider() {

            public String type() {
                return type;
            }

            public JsonObject schema() {
                return new JsonObject();
            }

            public com.google.gson.JsonArray devices(WebUser viewer) {
                return provider.devices(viewer);
            }

            public JsonObject overview(WebUser viewer, JsonObject input) {
                return provider.overview(viewer, input);
            }

            public JsonObject view(WebUser viewer, String id, String view, JsonObject input) throws Exception {
                return provider.view(viewer, id, view, input);
            }

            public JsonObject action(WebUser viewer, String id, String action, JsonObject input) throws Exception {
                return provider.action(viewer, id, action, input);
            }
        });
        JsonObject query = new JsonObject();
        query.addProperty("type", type);
        boolean[] valid = { true };
        CompletableFuture<JsonObject> result = WebPlatform
            .request(user, "/api/v1/devices/overview", query, false, () -> valid[0]);
        assertFalse(result.isDone());
        valid[0] = false;
        WebPlatform.pump();
        assertTrue(result.isCompletedExceptionally());
        valid[0] = true;
        result = WebPlatform.request(user, "/api/v1/devices/overview", query, false, () -> valid[0]);
        WebPlatform.pump();
        assertEquals(
            1,
            result.get()
                .get("total")
                .getAsInt());
        try {
            provider.action(user, "machine", "start", new JsonObject());
            fail("Read-only covers must reject remote operations");
        } catch (WebFailure expected) {
            assertEquals(405, expected.status);
        }
    }

    private void forbidden(WebUser viewer) throws Exception {
        try {
            provider.view(viewer, "machine", "state", new JsonObject());
            fail("Machine data escaped its visibility policy");
        } catch (WebFailure expected) {
            assertEquals(403, expected.status);
        }
    }

    private static class Fixture {

        final TestWorld world;
        Cover cover;
        final IGregTechTileEntity tile;
        boolean running = true, allowed = true, shutdown;
        int duration = 100;
        List<String> metrics = Arrays.asList("§a原生信息：维护正常§r", "<script>native</script>");
        String shutdownReason = "缺少能量";

        Fixture() throws Exception {
            world = allocate(TestWorld.class);
            world.loaded = true;
            Field field = World.class.getDeclaredField("provider");
            field.setAccessible(true);
            field.set(world, allocate(WorldProviderSurface.class));
            cover = allocate(Cover.class);
            IMetaTileEntity machine = (IMetaTileEntity) Proxy.newProxyInstance(
                IMetaTileEntity.class.getClassLoader(),
                new Class<?>[] { IMetaTileEntity.class, IMetricsExporter.class },
                (proxy, method, args) -> switch (method.getName()) {
                case "getMetaName" -> "反应釜";
                case "getStackForm", "getTankInfo" -> null;
                case "reportMetrics" -> metrics;
                default -> throw new AssertionError(method.getName());
                });
            tile = (IGregTechTileEntity) Proxy.newProxyInstance(
                IGregTechTileEntity.class.getClassLoader(),
                new Class<?>[] { IGregTechTileEntity.class, IMachineProgress.class },
                (proxy, method, args) -> switch (method.getName()) {
                case "getWorld" -> world;
                case "getCoverAtSide" -> cover;
                case "getMetaTileEntity" -> machine;
                case "getXCoord" -> 12;
                case "getYCoord" -> (short) 64;
                case "getZCoord" -> -5;
                case "isDead" -> false;
                case "isActive" -> running;
                case "isAllowedToWork" -> allowed;
                case "wasShutdown" -> shutdown;
                case "getLastShutDownReason" -> Proxy.newProxyInstance(
                    gregtech.api.util.shutdown.ShutDownReason.class.getClassLoader(),
                    new Class<?>[] { gregtech.api.util.shutdown.ShutDownReason.class },
                    (object, called, arguments) -> called.getName()
                        .equals("getDisplayString") ? shutdownReason : null);
                case "getProgress" -> 40;
                case "getMaxProgress" -> duration;
                case "getStoredEU" -> 12234L;
                case "getEUCapacity" -> Long.MAX_VALUE;
                case "getAverageElectricInput" -> 32L;
                case "getAverageElectricOutput" -> 0L;
                case "getSizeInventory" -> 0;
                default -> throw new AssertionError(method.getName());
                });
        }

        String attach(String id, UUID owner, String team, boolean enabled) {
            return (String) GregTechWebMachines
                .bridge("attach", new Object[] { id, owner, team, tile, ForgeDirection.NORTH, cover, enabled, "" });
        }
    }

    private static class TestWorld extends World {

        boolean loaded;
        int loads;

        TestWorld() {
            super(
                (ISaveHandler) null,
                "test",
                new WorldProviderSurface(),
                new WorldSettings(0, WorldSettings.GameType.SURVIVAL, false, false, WorldType.DEFAULT),
                new Profiler());
        }

        public boolean blockExists(int x, int y, int z) {
            return loaded;
        }

        public net.minecraft.tileentity.TileEntity getTileEntity(int x, int y, int z) {
            loads++;
            throw new AssertionError("Machine reads must never request chunks");
        }

        protected IChunkProvider createChunkProvider() {
            return null;
        }

        protected int func_152379_p() {
            return 0;
        }

        public Entity getEntityByID(int id) {
            return null;
        }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field.get(null), type));
    }
}
