package dev.gtnh.portprobe.api.web;

import static org.junit.Assert.*;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Reproduce dedicated-server linkage failures even though the test runtime includes client classes. */
public class WebServerCompatibilityTest {

    public static class ServerTexture {

        private final String textureName = "example:server_texture";
    }

    @Test
    public void missingClientModelFieldsDoNotHideServerTextureOrEscapeReflection() throws Exception {
        String name = "dev/gtnh/portprobe/api/web/HeadlessItemFixture";
        String base = ServerTexture.class.getName()
            .replace('.', '/');
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, name, null, base, null);
        writer
            .visitField(
                Opcodes.ACC_PRIVATE,
                "clientArmorModels",
                "[Lnet/minecraft/client/model/ModelBiped;",
                null,
                null)
            .visitEnd();
        MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, base, "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(1, 1);
        constructor.visitEnd();
        writer.visitEnd();
        byte[] bytes = writer.toByteArray();
        ClassLoader isolated = new ClassLoader(getClass().getClassLoader()) {

            @Override
            protected Class<?> loadClass(String requested, boolean resolve) throws ClassNotFoundException {
                if (requested.startsWith("net.minecraft.client."))
                    throw new ClassNotFoundException("client classes are absent on the dedicated server");
                if (requested.equals(name.replace('/', '.'))) {
                    Class<?> loaded = findLoadedClass(requested);
                    if (loaded == null) loaded = defineClass(requested, bytes, 0, bytes.length);
                    if (resolve) resolveClass(loaded);
                    return loaded;
                }
                return super.loadClass(requested, resolve);
            }
        };
        Object item = isolated.loadClass(name.replace('/', '.'))
            .getDeclaredConstructor()
            .newInstance();
        // This is the exact failing operation from the production stack trace.
        assertThrows(
            NoClassDefFoundError.class,
            () -> item.getClass()
                .getDeclaredField("textureName"));
        assertEquals("example:server_texture", WebCatalog.field(item, ServerTexture.class, "textureName"));
        assertEquals("example:server_texture", WebCatalog.field(item, "textureName"));
        assertNull(WebCatalog.field(item, "unknown_texture"));
    }

    @Test
    public void brokenProviderReturnsServiceErrorAndReleasesQueueForFollowingRequests() throws Exception {
        WebPlatform.clear();
        UUID uuid = UUID.randomUUID();
        WebUser user = new WebUser(uuid, "server-test");
        AtomicInteger mode = new AtomicInteger();
        WebPlatform.register(new WebDeviceProvider() {

            @Override
            public String type() {
                return "test:" + uuid;
            }

            @Override
            public JsonObject schema() {
                return new JsonObject();
            }

            @Override
            public JsonArray devices(WebUser viewer) {
                JsonArray result = new JsonArray();
                if (viewer.uuid.equals(uuid)) {
                    JsonObject device = new JsonObject();
                    device.addProperty("id", "headless-test");
                    result.add(device);
                }
                return result;
            }

            @Override
            public JsonObject view(WebUser viewer, String device, String view, JsonObject input) {
                if (mode.get() == 0) throw new NoClassDefFoundError("net/minecraft/client/model/ModelBiped");
                if (mode.get() == 1) throw new ExceptionInInitializerError("renderer unavailable");
                if (mode.get() == 2) throw new NoSuchMethodError("stripped client renderer method");
                JsonObject result = new JsonObject();
                result.addProperty("ok", true);
                return result;
            }

            @Override
            public JsonObject action(WebUser viewer, String device, String action, JsonObject input) {
                return view(viewer, device, action, input);
            }
        });
        try {
            for (int i = 0; i < 3; i++) {
                mode.set(i);
                CompletableFuture<JsonObject> failed = WebPlatform
                    .request(user, "/api/v1/devices/headless-test/views/state", new JsonObject(), false, () -> true);
                WebPlatform.pump();
                ExecutionException failure = assertThrows(ExecutionException.class, failed::get);
                assertTrue(failure.getCause() instanceof WebFailure);
                assertEquals(503, ((WebFailure) failure.getCause()).status);
                assertEquals(
                    "web_provider_unavailable",
                    failure.getCause()
                        .getMessage());
            }
            mode.set(3);
            CompletableFuture<JsonObject> recovered = WebPlatform
                .request(user, "/api/v1/devices/headless-test/views/state", new JsonObject(), false, () -> true);
            WebPlatform.pump();
            assertTrue(
                recovered.get()
                    .get("ok")
                    .getAsBoolean());
        } finally {
            WebPlatform.clear();
        }
    }

    @Test
    public void directoryReturnsProviderDiagnosticsForTheAuthenticatedIdentityOnly() throws Exception {
        UUID owner = UUID.randomUUID();
        String type = "test:" + owner;
        WebDeviceProvider provider = new WebDeviceProvider() {

            public String type() {
                return type;
            }

            public JsonObject schema() {
                return new JsonObject();
            }

            public JsonArray devices(WebUser user) {
                return new JsonArray();
            }

            public JsonArray diagnostics(WebUser user) {
                JsonArray rows = new JsonArray();
                if (owner.equals(user.uuid)) {
                    JsonObject row = new JsonObject();
                    row.addProperty("status", "read_denied");
                    rows.add(row);
                }
                return rows;
            }

            public JsonObject view(WebUser user, String device, String view, JsonObject input) {
                throw new AssertionError("diagnostics cannot grant access to a denied device");
            }

            public JsonObject action(WebUser user, String device, String action, JsonObject input) {
                throw new AssertionError("diagnostics cannot grant access to a denied device");
            }
        };
        WebPlatform.register(provider);
        for (UUID uuid : new UUID[] { owner, UUID.randomUUID() }) {
            CompletableFuture<JsonObject> request = WebPlatform
                .request(new WebUser(uuid, "fixture"), "/api/v1/devices", new JsonObject(), false, () -> true);
            WebPlatform.pump();
            int ownRows = 0;
            for (com.google.gson.JsonElement row : request.get()
                .getAsJsonArray("diagnostics"))
                if (type.equals(
                    row.getAsJsonObject()
                        .get("type")
                        .getAsString()))
                    ownRows++;
            assertEquals(owner.equals(uuid) ? 1 : 0, ownRows);
            CompletableFuture<JsonObject> forbidden = WebPlatform.request(
                new WebUser(uuid, "fixture"),
                "/api/v1/devices/denied/views/state",
                new JsonObject(),
                false,
                () -> true);
            WebPlatform.pump();
            assertThrows(ExecutionException.class, forbidden::get);
        }
        WebPlatform.clear();
    }

    @Test
    public void recipeIndexSkipsBrokenServerEntryAndContinues() {
        java.util.concurrent.atomic.AtomicBoolean reached = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.function.Supplier<java.util.Iterator<WebRecipes.Entry>> source = () -> java.util.Arrays
            .asList(new WebRecipes.Entry() {

                @Override
                public net.minecraft.item.ItemStack output() {
                    throw new NoClassDefFoundError("net/minecraft/client/model/ModelBiped");
                }

                @Override
                public JsonObject describe() {
                    return new JsonObject();
                }
            }, new WebRecipes.Entry() {

                @Override
                public net.minecraft.item.ItemStack output() {
                    reached.set(true);
                    return null;
                }

                @Override
                public JsonObject describe() {
                    return new JsonObject();
                }
            })
            .iterator();
        WebRecipes.register(source);
        try {
            WebRecipes.start();
            for (int i = 0; i < 100 && !reached.get(); i++) WebRecipes.tick();
            assertTrue(reached.get());
        } finally {
            WebRecipes.clear();
            ((java.util.List<?>) WebCatalog.field(WebRecipes.class, WebRecipes.class, "sources")).remove(source);
        }
    }
}
