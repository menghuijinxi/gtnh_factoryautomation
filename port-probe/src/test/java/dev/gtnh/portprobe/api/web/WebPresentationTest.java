package dev.gtnh.portprobe.api.web;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.webaccount.PresentationData;

public class WebPresentationTest {

    @BeforeClass
    public static void vanillaFluidFixture() throws Exception {
        // Forge expects registered vanilla water/lava before initializing its fluid registry.
        Class<?> type = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field field = type.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Object unsafe = field.get(null);
        java.lang.reflect.Field loader = cpw.mods.fml.common.Loader.class.getDeclaredField("instance");
        loader.setAccessible(true);
        if (loader.get(null) == null) loader.set(
            null,
            type.getMethod("allocateInstance", Class.class)
                .invoke(unsafe, cpw.mods.fml.common.Loader.class));
        for (String name : new String[] { "water", "lava" }) {
            java.lang.reflect.Field target = net.minecraft.init.Blocks.class.getDeclaredField(name);
            if (target.get(null) != null) continue;
            Object base = type.getMethod("staticFieldBase", java.lang.reflect.Field.class)
                .invoke(unsafe, target);
            long offset = (Long) type.getMethod("staticFieldOffset", java.lang.reflect.Field.class)
                .invoke(unsafe, target);
            net.minecraft.block.Block block = new net.minecraft.block.Block(
                net.minecraft.block.material.Material.water) {}.setBlockName(name);
            type.getMethod("putObject", Object.class, long.class, Object.class)
                .invoke(unsafe, base, offset, block);
        }
    }

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void presentationCursorStopsAtTheTargetEvenWhenMoreTextsArrive() throws Exception {
        start(UUID.randomUUID(), new Object());
        WebPresentation.Updates initial = WebPresentation.updates("", 0);
        java.lang.reflect.Field active = WebPresentation.class.getDeclaredField("active");
        active.setAccessible(true);
        Object service = active.get(null);
        java.lang.reflect.Method changed = WebPresentation.class.getDeclaredMethod("changed", String.class);
        changed.setAccessible(true);
        for (int n = 0; n < 300; n++) changed.invoke(service, "key" + n);
        long target = WebPresentation.updates("", 0).version;
        WebPresentation.Updates page = WebPresentation.updates(initial.epoch, initial.version, target);
        assertEquals(128, page.keys.size());
        for (int n = 300; n < 400; n++) changed.invoke(service, "key" + n);
        int count = page.keys.size();
        while (page.more) {
            page = WebPresentation.updates(page.epoch, page.version, target);
            count += page.keys.size();
        }
        assertEquals(300, count);
        assertEquals(target, page.version);
        assertEquals(100, WebPresentation.updates(page.epoch, page.version).keys.size());
    }

    @Test
    public void nativeResourceUploadsKeepIdentityAndCachedImagesAcrossReconnects() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        NBTTagCompound identity = new NBTTagCompound();
        identity.setString("StackType", "essentia");
        identity.setString("AspectTag", "aer");
        identity.setLong("Cnt", 1);
        JsonObject defaults = new JsonObject();
        defaults.addProperty("name", "Aer");
        defaults.addProperty("registry", "thaumcraft:essentia:aer");
        defaults.addProperty("resourceType", "essentia");
        defaults.addProperty("tagged", false);
        JsonObject item = WebCatalog.describeResource(identity, defaults, null, 9000);
        lookup(player, item);
        assertFalse(
            "Older providers must not receive an unknown descriptor",
            game(player, connection, command("poll"), new byte[0]).has("task"));
        JsonObject hello = command("hello");
        hello.addProperty("aeResources", true);
        game(player, connection, hello, new byte[0]);
        JsonObject task = game(player, connection, command("poll"), new byte[0]).getAsJsonObject("task");
        assertTrue(
            task.get("aeResource")
                .getAsBoolean());
        assertFalse(task.has("fluid"));
        NBTTagCompound received = net.minecraft.nbt.CompressedStreamTools.func_152457_a(
            java.util.Base64.getDecoder()
                .decode(
                    task.get("nbt")
                        .getAsString()),
            new net.minecraft.nbt.NBTSizeTracker(1048576));
        assertEquals(identity, received);
        byte[] png = PresentationCacheTest.png(0xffaaffff);
        game(player, connection, begin(task, png, "风之源质"), new byte[0]);
        JsonObject chunk = command("chunk");
        chunk.add("token", task.get("token"));
        chunk.addProperty("offset", 0);
        game(player, connection, chunk, png);
        JsonObject shown = lookup(player, item);
        assertEquals(
            "风之源质",
            shown.get("name")
                .getAsString());
        assertEquals(
            "essentia",
            shown.get("resourceType")
                .getAsString());
        assertEquals(
            "/api/v1/icons/" + PresentationData.hash(png),
            shown.get("icon")
                .getAsString());
        assertArrayEquals(
            png,
            WebPresentation.image(player, PresentationData.hash(png))
                .get(5, TimeUnit.SECONDS));
        assertFalse(game(player, connection, command("poll"), new byte[0]).has("task"));
        WebPresentation.disconnect(player, connection);
        Object nextConnection = new Object();
        game(player, nextConnection, hello, new byte[0]);
        assertEquals(
            "风之源质",
            lookup(player, item).get("name")
                .getAsString());
        assertNotNull(
            "Reconnect still schedules the required fresh render",
            game(player, nextConnection, command("poll"), new byte[0]).getAsJsonObject("task"));
        WebPresentation.enter(player);
        try {
            assertTrue(
                WebCatalog.matches(
                    WebCatalog.describe(
                        item.get("key")
                            .getAsString()),
                    "feng"));
        } finally {
            WebPresentation.leave();
        }
    }

    @Test
    public void bulkTextSyncIncludesNativeResourcesOnlyForCapableProviders() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        NBTTagCompound identity = new NBTTagCompound();
        identity.setString("StackType", "future_resource_type");
        JsonObject defaults = new JsonObject();
        defaults.addProperty("name", "Future resource");
        defaults.addProperty("tagged", false);
        WebCatalog.describeResource(identity, defaults, null, 1);
        JsonObject hello = command("hello");
        hello.addProperty("textSync", true);
        game(player, connection, hello, new byte[0]);
        assertFalse(game(player, connection, command("poll"), new byte[0]).has("texts"));
        WebPresentation.disconnect(player, connection);
        connection = new Object();
        hello.addProperty("aeResources", true);
        game(player, connection, hello, new byte[0]);
        JsonArray texts = game(player, connection, command("poll"), new byte[0]).getAsJsonArray("texts");
        assertEquals(1, texts.size());
        assertTrue(
            texts.get(0)
                .getAsJsonObject()
                .get("aeResource")
                .getAsBoolean());
    }

    @Test
    public void privateResourceVariantsAreNotPublishedToOtherProvidersOrThePublicPicker() {
        NBTTagCompound identity = new NBTTagCompound();
        identity.setString("StackType", "private_resource");
        identity.setString("Owner", "private-owner");
        JsonObject defaults = new JsonObject();
        defaults.addProperty("tagged", true);
        defaults.addProperty("name", "Private resource");
        JsonObject row = WebCatalog.describeResource(identity, defaults, null, 1);
        String key = row.get("key")
            .getAsString();
        assertEquals(
            key.substring(0, 12),
            row.get("variant")
                .getAsString());
        assertFalse(WebCatalog.presentationPublic(key));
        JsonObject query = new JsonObject();
        query.addProperty("type", "all");
        assertEquals(
            0,
            WebCatalog.search(query)
                .get("total")
                .getAsInt());
        identity.setString("Owner", "mutated-caller");
        assertEquals(
            "private-owner",
            WebCatalog.resourceIdentity(key)
                .getString("Owner"));
        WebCatalog.resourceIdentity(key)
            .setString("Owner", "mutated-reader");
        assertEquals(
            "private-owner",
            WebCatalog.resourceIdentity(key)
                .getString("Owner"));
    }

    @After
    public void stop() {
        WebPresentation.stop();
        WebCatalog.clear();
        WebRecipes.clear();
    }

    @Test
    public void automaticPatternsResolveOnlyServerIndexedRecipesAndRejectPreviousGenerations() throws Exception {
        Item item = new Item().setUnlocalizedName("auto_pattern_output");
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 31986, "auto_patterns:output_" + UUID.randomUUID(), item);
        ItemStack output = new ItemStack(item, 1, 0);
        Object nativeRecipe = new Object();
        WebRecipes.Entry entry = new WebRecipes.Entry() {

            @Override
            public ItemStack output() {
                return output;
            }

            @Override
            public Object nativeRecipe() {
                return nativeRecipe;
            }

            @Override
            public JsonObject describe() {
                JsonObject row = new JsonObject();
                row.addProperty("machine", "workbench");
                return row;
            }
        };
        java.util.function.Supplier<java.util.Iterator<WebRecipes.Entry>> source = () -> java.util.Collections
            .singletonList(entry)
            .iterator();
        WebRecipes.register(source);
        try {
            WebRecipes.start();
            for (int i = 0; i < 100; i++) WebRecipes.tick();
            JsonObject parameters = new JsonObject();
            parameters.addProperty("item", WebCatalog.key(output));
            JsonObject row = WebRecipes.query(parameters)
                .getAsJsonArray("recipes")
                .get(0)
                .getAsJsonObject();
            String first = row.get("id")
                .getAsString();
            assertTrue(
                row.get("autoPattern")
                    .getAsBoolean());
            assertSame(
                nativeRecipe,
                WebRecipes.require(first)
                    .nativeRecipe());
            assertSame(entry, WebRecipes.require(first));
            WebRecipes.start();
            for (int i = 0; i < 100; i++) WebRecipes.tick();
            String second = WebRecipes.query(parameters)
                .getAsJsonArray("recipes")
                .get(0)
                .getAsJsonObject()
                .get("id")
                .getAsString();
            assertNotEquals(first, second);
            assertSame(entry, WebRecipes.require(second));
            for (String id : new String[] { first, "client_fabricated_recipe", "" }) {
                try {
                    WebRecipes.require(id);
                    fail("Unindexed recipe accepted");
                } catch (WebFailure failure) {
                    assertEquals("recipe_expired", failure.getMessage());
                }
            }
        } finally {
            ((java.util.List<?>) WebCatalog.field(WebRecipes.class, WebRecipes.class, "sources")).remove(source);
        }
    }

    @Test
    public void recipeCategoriesUseNativeTextAndDemandIconsWithoutBecomingInventoryItems() throws Exception {
        UUID player = UUID.randomUUID(), other = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        JsonObject category = WebCatalog.recipeCategory("fixture.assemblyline", "Assemblyline Process");
        String key = category.get("presentationKey")
            .getAsString();
        assertTrue(WebCatalog.presentationPublic(key));
        assertEquals(
            "fixture.assemblyline",
            WebCatalog.presentationTask(key)
                .get("recipeCategory")
                .getAsString());
        assertFalse(
            WebCatalog.presentationTask(key)
                .has("registry"));
        // Old clients cannot interpret category descriptors and must never receive them.
        JsonObject hello = command("hello");
        hello.addProperty("textSync", true);
        game(player, connection, hello, new byte[0]);
        lookup(player, category);
        JsonObject legacy = game(player, connection, command("poll"), new byte[0]);
        assertFalse(legacy.has("task"));
        assertFalse(legacy.has("texts"));
        WebPresentation.disconnect(player, connection);
        connection = new Object();
        hello.addProperty("recipeCategories", true);
        game(player, connection, hello, new byte[0]);
        JsonObject batch = game(player, connection, command("poll"), new byte[0]);
        assertEquals(
            1,
            batch.getAsJsonArray("texts")
                .size());
        PresentationData text = new PresentationData("装配线加工", Arrays.asList("机器类型：装配线"));
        JsonObject row = text.json();
        row.addProperty("presentationKey", key);
        row.addProperty("textHash", text.textHash);
        JsonArray rows = new JsonArray();
        rows.add(row);
        JsonObject upload = command("texts");
        upload.add("token", batch.get("textToken"));
        assertTrue(
            game(
                player,
                connection,
                upload,
                rows.toString()
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)).get("textsDone")
                        .getAsBoolean());
        assertEquals(
            "装配线加工",
            lookup(player, category).get("name")
                .getAsString());
        // Category labels are searched using the same localized name, tooltip and pinyin as items.
        Item item = new Item().setUnlocalizedName("recipe_category_output");
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 31987, "categories:output_" + UUID.randomUUID(), item);
        ItemStack output = new ItemStack(item, 1, 0);
        WebRecipes.register(() -> java.util.Collections.<WebRecipes.Entry>singletonList(new WebRecipes.Entry() {

            @Override
            public ItemStack output() {
                return output;
            }

            @Override
            public String machine() {
                return "Assemblyline Process";
            }

            @Override
            public JsonObject machinePresentation() {
                return WebCatalog.recipeCategory("fixture.assemblyline", machine());
            }

            @Override
            public JsonObject describe() {
                JsonObject result = new JsonObject();
                result.addProperty("machine", machine());
                return result;
            }
        })
            .iterator());
        WebRecipes.start();
        for (int i = 0; i < 100; i++) WebRecipes.tick();
        for (UUID viewer : new UUID[] { player, other }) {
            WebPresentation.enter(viewer);
            try {
                assertEquals(
                    1,
                    WebCatalog.search(new JsonObject())
                        .get("total")
                        .getAsInt());
                for (String query : new String[] { "装配线", "zhuangpeixian", "zpx", "Assemblyline" }) {
                    JsonObject input = new JsonObject();
                    input.addProperty("item", WebCatalog.key(output));
                    input.addProperty("q", query);
                    JsonObject result = WebRecipes.query(input);
                    assertEquals(
                        query,
                        1,
                        result.get("total")
                            .getAsInt());
                    assertEquals(
                        "装配线加工",
                        result.getAsJsonArray("recipes")
                            .get(0)
                            .getAsJsonObject()
                            .get("machine")
                            .getAsString());
                    assertTrue(
                        result.getAsJsonArray("recipes")
                            .get(0)
                            .getAsJsonObject()
                            .has("machineDisplay"));
                }
            } finally {
                WebPresentation.leave();
            }
        }
        // Bulk text alone must not mark a PNG as checked. It remains a visible, demand-driven upload.
        JsonObject task = game(player, connection, command("poll"), new byte[0]).getAsJsonObject("task");
        assertEquals(
            "fixture.assemblyline",
            task.get("recipeCategory")
                .getAsString());
        byte[] png = PresentationCacheTest.png(0xff77aacc);
        game(player, connection, begin(task, png, "装配线加工"), new byte[0]);
        JsonObject chunk = command("chunk");
        chunk.add("token", task.get("token"));
        chunk.addProperty("offset", 0);
        game(player, connection, chunk, png);
        assertFalse(game(player, connection, command("poll"), new byte[0]).has("task"));
        WebPresentation.stop();
        WebCatalog.clear();
        start(player, new Object());
        JsonObject restored = lookup(player, WebCatalog.recipeCategory("fixture.assemblyline", "Assemblyline Process"));
        assertEquals(
            key,
            restored.get("presentationKey")
                .getAsString());
        assertEquals(
            "装配线加工",
            restored.get("name")
                .getAsString());
        assertArrayEquals(
            png,
            WebPresentation.image(player, PresentationData.hash(png))
                .get(5, TimeUnit.SECONDS));
    }

    @Test
    public void negotiatedLanesAreDistinctAndInlineUploadsAcknowledgeNextWork() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        JsonObject hello = command("hello");
        hello.addProperty("pipeline", true);
        assertEquals(
            3,
            game(player, connection, hello, new byte[0]).get("pipeline")
                .getAsInt());
        for (int n = 0; n < 8; n++) {
            Fluid fluid = new Fluid("pipeline_" + UUID.randomUUID());
            FluidRegistry.registerFluid(fluid);
            lookup(player, WebCatalog.describe(new FluidStack(fluid, 1), 1));
        }
        java.util.Set<String> leased = new java.util.HashSet<>();
        JsonObject[] tasks = new JsonObject[3];
        for (int lane = 0; lane < 3; lane++) {
            JsonObject poll = command("poll");
            poll.addProperty("lane", lane);
            tasks[lane] = game(player, connection, poll, new byte[0]).getAsJsonObject("task");
            assertNotNull(tasks[lane]);
            assertTrue(
                leased.add(
                    tasks[lane].get("presentationKey")
                        .getAsString()));
        }
        for (int lane = 0; lane < 3; lane++) {
            byte[] png = PresentationCacheTest.png(0xff113300 + lane);
            JsonObject input = begin(tasks[lane], png, "流水线图标" + lane);
            input.addProperty("lane", lane);
            JsonObject done = game(player, connection, input, png);
            assertTrue(
                done.toString(),
                done.get("done")
                    .getAsBoolean());
            assertTrue(done.has("task"));
            assertTrue(
                leased.add(
                    done.getAsJsonObject("task")
                        .get("presentationKey")
                        .getAsString()));
        }
        enable(player, connection, false);
        JsonObject poll = command("poll");
        poll.addProperty("lane", 1);
        assertEquals(
            "presentation_disabled",
            game(player, connection, poll, new byte[0]).get("error")
                .getAsString());
    }

    @Test
    public void bulkTextChangesNotifyCachedBrowsersEvenWhenStockDoesNotChange() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        Fluid fluid = new Fluid("text_revision_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        String key = WebCatalog.key(new FluidStack(fluid, 1));
        WebPresentation.Updates initial = WebPresentation.updates("", 0);
        JsonObject hello = command("hello");
        hello.addProperty("textSync", true);
        game(player, connection, hello, new byte[0]);
        JsonObject batch = game(player, connection, command("poll"), new byte[0]);
        JsonArray rows = new JsonArray();
        PresentationData data = new PresentationData("后台中文名字", Arrays.asList("新描述"));
        for (com.google.gson.JsonElement value : batch.getAsJsonArray("texts")) {
            JsonObject row = data.json();
            row.addProperty("textHash", data.textHash);
            row.add(
                "presentationKey",
                value.getAsJsonObject()
                    .get("presentationKey"));
            rows.add(row);
        }
        JsonObject upload = command("texts");
        upload.add("token", batch.get("textToken"));
        game(
            player,
            connection,
            upload,
            rows.toString()
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        WebPresentation.Updates changed = WebPresentation.updates(initial.epoch, initial.version);
        assertFalse(changed.reset);
        assertTrue(changed.keys.contains(key));
        assertTrue(changed.version > initial.version);
        assertTrue(WebPresentation.updates(changed.epoch, changed.version).keys.isEmpty());
        enable(player, connection, false);
        assertTrue(WebPresentation.updates(changed.epoch, changed.version).reset);
    }

    private static JsonObject game(UUID player, Object connection, JsonObject request, byte[] bytes) throws Exception {
        CompletableFuture<String> reply = new CompletableFuture<>();
        WebPresentation.gameRequest(player, connection, request.toString(), bytes, reply::complete);
        return new JsonParser().parse(reply.get(5, TimeUnit.SECONDS))
            .getAsJsonObject();
    }

    private static JsonObject command(String action) {
        JsonObject request = new JsonObject();
        request.addProperty("action", action);
        return request;
    }

    private void start(UUID player, Object connection) throws Exception {
        WebPresentation.start(
            temporary.getRoot()
                .toPath());
        long until = System.currentTimeMillis() + 5000;
        JsonObject hello;
        do {
            hello = game(player, connection, command("hello"), new byte[0]);
            if (!hello.has("error")) return;
            Thread.sleep(20);
        } while (System.currentTimeMillis() < until);
        fail("Cache failed to load: " + hello);
    }

    private static JsonObject lookup(UUID player, JsonObject item) {
        WebPresentation.authorize(player, item);
        JsonObject input = new JsonObject();
        JsonArray keys = new JsonArray();
        keys.add(item.get("presentationKey"));
        input.add("keys", keys);
        return WebPresentation.request(player, input)
            .getAsJsonArray("items")
            .get(0)
            .getAsJsonObject();
    }

    private static void enable(UUID player, Object connection, boolean value) throws Exception {
        JsonObject toggle = command("toggle");
        toggle.addProperty("enabled", value);
        assertEquals(
            value,
            game(player, connection, toggle, new byte[0]).get("enabled")
                .getAsBoolean());
    }

    private static JsonObject begin(JsonObject task, byte[] png, String name) {
        PresentationData data = new PresentationData(name, Arrays.asList("测试描述"));
        JsonObject request = data.json();
        request.addProperty("action", "begin");
        request.add("token", task.get("token"));
        request.addProperty("imageHash", PresentationData.hash(png));
        request.addProperty("textHash", data.textHash);
        request.addProperty("size", png.length);
        return request;
    }

    @Test
    public void missingPresentationServiceReturnsNativeDefaultsWithStableCacheKeys() throws Exception {
        WebPresentation.stop();
        Item type = new Item() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                return "Server default item";
            }
        }.setHasSubtypes(true);
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 31989, "presentationfixture:default_item", type);
        ItemStack stack = new ItemStack(type, 1, 32767);
        JsonObject item = WebCatalog.describe(stack, 12234);
        assertEquals(
            "0ce5662656cfd31bb0ae6788d5772f436a6ae860d7851082580da9596797704f",
            item.get("presentationKey")
                .getAsString());
        assertEquals(
            "Server default item",
            item.get("name")
                .getAsString());
        assertEquals(
            "",
            item.get("icon")
                .getAsString());
        assertEquals(
            0,
            item.getAsJsonArray("description")
                .size());
        assertEquals(
            "12234",
            item.get("count")
                .getAsString());
        assertEquals(
            "42",
            WebCatalog.describe(stack, 42)
                .get("count")
                .getAsString());
        assertEquals(
            "12234",
            item.get("count")
                .getAsString());
        Fluid fluid = new Fluid("presentationfixture_default_fluid") {

            @Override
            public String getLocalizedName(FluidStack value) {
                return "Server default fluid";
            }
        };
        FluidRegistry.registerFluid(fluid);
        JsonObject row = WebCatalog.describe(new FluidStack(fluid, 1000), 9876543210L);
        assertEquals(
            "503fc1dfdc05be09fafad28ea40213e77cca9dd8f5dd8f75fc1db000b39baf47",
            row.get("presentationKey")
                .getAsString());
        assertEquals(
            "Server default fluid",
            row.get("name")
                .getAsString());
        assertEquals(
            "",
            row.get("icon")
                .getAsString());
        assertEquals(
            "9876543210",
            row.get("count")
                .getAsString());
        assertEquals(2, WebCatalog.presentationCount());
        assertEquals(
            "presentationfixture:default_item",
            WebCatalog.presentationTask(
                item.get("presentationKey")
                    .getAsString())
                .get("registry")
                .getAsString());
    }

    @Test
    public void bulkNamesAreSearchableBeforeAnyWebOrIconRequestAndRetainPrivateNbtPolicy() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        JsonObject hello = command("hello");
        hello.addProperty("textSync", true);
        game(player, connection, hello, new byte[0]);
        Item item = new Item().setUnlocalizedName("bulk_default");
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 31991, "bulk:text_" + UUID.randomUUID(), item);
        JsonObject first = WebCatalog.describe(new ItemStack(item, 1, 1), 1);
        JsonObject second = WebCatalog.describe(new ItemStack(item, 1, 2), 1);
        ItemStack privateStack = new ItemStack(item, 1, 3);
        NBTTagCompound secret = new NBTTagCompound();
        secret.setString("secret", "not public");
        privateStack.setTagCompound(secret);
        WebCatalog.describe(privateStack, 1);
        JsonObject batch = game(player, connection, command("poll"), new byte[0]);
        assertFalse(batch.has("task"));
        assertEquals(
            2,
            batch.getAsJsonArray("texts")
                .size());
        JsonArray rows = new JsonArray();
        for (com.google.gson.JsonElement descriptor : batch.getAsJsonArray("texts")) {
            assertFalse(
                descriptor.getAsJsonObject()
                    .has("nbt"));
            PresentationData data = new PresentationData("批量铜导线", Arrays.asList("不等待图标渲染的描述"));
            JsonObject row = data.json();
            row.add(
                "presentationKey",
                descriptor.getAsJsonObject()
                    .get("presentationKey"));
            row.addProperty("textHash", data.textHash);
            rows.add(row);
        }
        JsonObject upload = command("texts");
        upload.add("token", batch.get("textToken"));
        byte[] bytes = rows.toString()
            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        JsonObject forged = command("texts");
        forged.addProperty("token", "wrong lease");
        assertTrue(game(player, connection, forged, bytes).has("error"));
        assertTrue(
            game(player, connection, upload, bytes).get("textsDone")
                .getAsBoolean());
        WebPresentation.enter(player);
        try {
            JsonObject parameters = new JsonObject();
            parameters.addProperty("q", "tongdaoxian");
            JsonObject search = WebCatalog.search(parameters);
            assertEquals(
                2,
                search.get("total")
                    .getAsInt());
            assertEquals(
                "",
                search.getAsJsonArray("items")
                    .get(0)
                    .getAsJsonObject()
                    .get("icon")
                    .getAsString());
            assertEquals(
                "不等待图标渲染的描述",
                search.getAsJsonArray("items")
                    .get(0)
                    .getAsJsonObject()
                    .getAsJsonArray("description")
                    .get(0)
                    .getAsString());
        } finally {
            WebPresentation.leave();
        }
        assertFalse(game(player, connection, command("poll"), new byte[0]).has("texts"));
        // Text does not count as checking the PNG. Demand still dispatches the native render on this connection.
        lookup(player, first);
        assertTrue(game(player, connection, command("poll"), new byte[0]).has("task"));
        assertEquals(
            second.get("meta")
                .getAsInt(),
            2);
        WebPresentation.disconnect(player, connection);
        Object reconnect = new Object();
        game(player, reconnect, hello, new byte[0]);
        assertEquals(
            "批量铜导线",
            lookup(player, first).get("name")
                .getAsString());
    }

    @Test
    public void fluidTextProgressIsIndependentWithoutDuplicatesOrLeakingPrivateVariants() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        JsonObject hello = command("hello");
        hello.addProperty("textSync", true);
        game(player, connection, hello, new byte[0]);
        Item item = new Item().setHasSubtypes(true);
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 31985, "fluid_text:backlog_" + UUID.randomUUID(), item);
        java.util.Set<String> expected = new java.util.HashSet<>();
        for (int i = 0; i < 80; i++) expected.add(WebCatalog.key(new ItemStack(item, 1, i)));
        Fluid fluid = new Fluid("fluid_text_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        expected.add(WebCatalog.key(new FluidStack(fluid, 1000)));
        for (int i = 0; i < 40; i++) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("recipeVariant", i);
            FluidStack variant = new FluidStack(fluid, 1000, tag);
            WebCatalog.publish(variant);
            expected.add(WebCatalog.key(variant));
        }
        NBTTagCompound secret = new NBTTagCompound();
        secret.setString("private", "not a public recipe");
        String privateKey = WebCatalog.key(new FluidStack(fluid, 1000, secret));
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int batchIndex = 0; batchIndex < 40; batchIndex++) {
            JsonObject batch = game(player, connection, command("poll"), new byte[0]);
            if (!batch.has("texts")) break;
            JsonArray texts = batch.getAsJsonArray("texts"), rows = new JsonArray();
            assertTrue(texts.size() <= 8);
            if (batchIndex == 0) {
                JsonObject retried = game(player, connection, command("poll"), new byte[0]);
                assertEquals(batch.get("textToken"), retried.get("textToken"));
                assertEquals(
                    texts.size(),
                    retried.getAsJsonArray("texts")
                        .size());
            }
            int itemCount = 0, fluidCount = 0;
            for (com.google.gson.JsonElement value : texts) {
                JsonObject descriptor = value.getAsJsonObject();
                String key = descriptor.get("presentationKey")
                    .getAsString();
                assertNotEquals(privateKey, key);
                assertTrue("A completed text must not be sent twice", seen.add(key));
                if (descriptor.has("fluid")) fluidCount++;
                else itemCount++;
                PresentationData data = new PresentationData("Native name", java.util.Collections.emptyList());
                JsonObject row = data.json();
                row.add("presentationKey", descriptor.get("presentationKey"));
                row.addProperty("textHash", data.textHash);
                rows.add(row);
            }
            if (batchIndex < 2) {
                assertTrue("Items must also make progress", itemCount > 0);
                assertTrue("Fluids must not wait for the item backlog", fluidCount > 0);
            }
            JsonObject upload = command("texts");
            upload.add("token", batch.get("textToken"));
            assertTrue(
                game(
                    player,
                    connection,
                    upload,
                    rows.toString()
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)).get("textsDone")
                            .getAsBoolean());
            if (batchIndex == 0) {
                Fluid late = new Fluid("fluid_text_late_" + UUID.randomUUID());
                FluidRegistry.registerFluid(late);
                expected.add(WebCatalog.key(new FluidStack(late, 1)));
            }
        }
        assertEquals(expected, seen);
        assertFalse(game(player, connection, command("poll"), new byte[0]).has("texts"));
    }

    @Test
    public void uploadedEnglishNamesRemainSearchableByNativeChineseTooltipsForOwnAndSharedViewers() throws Exception {
        UUID player = UUID.randomUUID(), other = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        JsonObject hello = command("hello");
        hello.addProperty("textSync", true);
        game(player, connection, hello, new byte[0]);
        Item item = new Item().setUnlocalizedName("tooltip_default");
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 31988, "tooltips:machine_" + UUID.randomUUID(), item);
        WebCatalog.describe(new ItemStack(item, 1, 0), 1);
        JsonObject batch = game(player, connection, command("poll"), new byte[0]);
        PresentationData data = new PresentationData("Advanced Circuit Assembly Line", Arrays.asList("机器类型：电路装配线"));
        JsonObject row = data.json();
        row.add(
            "presentationKey",
            batch.getAsJsonArray("texts")
                .get(0)
                .getAsJsonObject()
                .get("presentationKey"));
        row.addProperty("textHash", data.textHash);
        JsonArray rows = new JsonArray();
        rows.add(row);
        JsonObject upload = command("texts");
        upload.add("token", batch.get("textToken"));
        assertTrue(
            game(
                player,
                connection,
                upload,
                rows.toString()
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)).get("textsDone")
                        .getAsBoolean());
        WebPresentation.disconnect(player, connection);
        for (UUID viewer : new UUID[] { player, other }) {
            WebPresentation.enter(viewer);
            try {
                for (String query : new String[] { "电路装配", "dianluzhuangp", "dlzpx", "电路zhuangpei" }) {
                    JsonObject parameters = new JsonObject();
                    parameters.addProperty("q", query);
                    JsonObject result = WebCatalog.search(parameters);
                    assertEquals(
                        query,
                        1,
                        result.get("total")
                            .getAsInt());
                    assertEquals(
                        "Advanced Circuit Assembly Line",
                        result.getAsJsonArray("items")
                            .get(0)
                            .getAsJsonObject()
                            .get("name")
                            .getAsString());
                }
            } finally {
                WebPresentation.leave();
            }
        }
        assertFalse(game(player, new Object(), command("hello"), new byte[0]).has("task"));
    }

    @Test
    public void filteredDescriptionsDoNotGrantOrEvictDisplayedImagePermissionsAndReadsCoalesce() throws Exception {
        UUID owner = UUID.randomUUID(), viewer = UUID.randomUUID();
        Object connection = new Object();
        start(owner, connection);
        enable(owner, connection, true);
        Fluid fluid = new Fluid("grant_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        JsonObject item = WebCatalog.describe(new FluidStack(fluid, 1000), 1);
        lookup(owner, item);
        JsonObject task = game(owner, connection, command("poll"), new byte[0]).getAsJsonObject("task");
        byte[] png = PresentationCacheTest.png(0xff112233);
        game(owner, connection, begin(task, png, "中文流体"), new byte[0]);
        JsonObject chunk = command("chunk");
        chunk.add("token", task.get("token"));
        chunk.addProperty("offset", 0);
        game(owner, connection, chunk, png);
        JsonObject described;
        WebPresentation.enter(viewer);
        try {
            described = WebCatalog.describe(new FluidStack(fluid, 1000), 1);
        } finally {
            WebPresentation.leave();
        }
        String hash = PresentationData.hash(png);
        assertTrue(
            WebPresentation.image(viewer, hash)
                .isCompletedExceptionally());
        WebPresentation.authorize(viewer, described);
        java.lang.reflect.Field active = WebPresentation.class.getDeclaredField("active");
        active.setAccessible(true);
        java.lang.reflect.Field worker = WebPresentation.class.getDeclaredField("imageIo");
        worker.setAccessible(true);
        java.util.concurrent.ThreadPoolExecutor pool = (java.util.concurrent.ThreadPoolExecutor) worker
            .get(active.get(null));
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        for (int i = 0; i < 2; i++) pool.execute(() -> {
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread()
                    .interrupt();
            }
        });
        try {
            CompletableFuture<byte[]> first = WebPresentation.image(viewer, hash);
            for (int i = 0; i < 300; i++) assertSame(first, WebPresentation.image(viewer, hash));
            release.countDown();
            assertArrayEquals(png, first.get(5, TimeUnit.SECONDS));
        } finally {
            release.countDown();
        }
    }

    @Test
    public void ordinaryItemUploadSupportsNumericMetadataAndReadOnlyCatalogRequests() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        Item type = new Item() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                return "Server default " + stack.getItemDamage();
            }
        }.setHasSubtypes(true);
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        String registry = "webpresentation:item_" + UUID.randomUUID();
        register.invoke(Item.itemRegistry, 31990, registry, type);
        ItemStack stack = new ItemStack(type, 1, 32767);
        JsonObject item = WebCatalog.describe(stack, 12234);
        assertTrue(
            item.getAsJsonPrimitive("meta")
                .isNumber());
        lookup(player, item);
        JsonObject task = game(player, connection, command("poll"), new byte[0]).getAsJsonObject("task");
        assertEquals(
            32767,
            task.get("meta")
                .getAsInt());
        byte[] png = PresentationCacheTest.png(0xff22aabb);
        game(player, connection, begin(task, png, "客户端铜导线"), new byte[0]);
        JsonObject chunk = command("chunk");
        chunk.add("token", task.get("token"));
        chunk.addProperty("offset", 0);
        assertTrue(
            game(player, connection, chunk, png).get("done")
                .getAsBoolean());
        JsonObject cached = lookup(player, item);
        assertEquals(
            "客户端铜导线",
            cached.get("name")
                .getAsString());
        assertEquals(
            32767,
            cached.get("meta")
                .getAsInt());
        assertTrue(
            cached.getAsJsonPrimitive("meta")
                .isNumber());
        assertEquals(
            "/api/v1/icons/" + PresentationData.hash(png),
            cached.get("icon")
                .getAsString());
        assertTrue(WebCatalog.matches(cached, "tdx"));
        assertTrue(WebCatalog.matches(cached, "32767"));
        WebPresentation.enter(player);
        try {
            JsonObject described = WebCatalog.describe(stack, 12234);
            assertEquals(
                "客户端铜导线",
                described.get("name")
                    .getAsString());
            assertEquals(
                "12234",
                described.get("count")
                    .getAsString());
            assertEquals(
                32767,
                described.get("meta")
                    .getAsInt());
        } finally {
            WebPresentation.leave();
        }
        WebUser user = new WebUser(player, "test");
        JsonObject parameters = new JsonObject();
        parameters.addProperty("q", "tongdaoxian");
        CompletableFuture<JsonObject> response = WebPlatform
            .request(user, "/api/v1/catalog/items", parameters, false, () -> true);
        WebPlatform.pump();
        assertEquals(
            1,
            response.get(5, TimeUnit.SECONDS)
                .getAsJsonArray("items")
                .size());
        assertFalse(game(player, connection, command("poll"), new byte[0]).has("task"));
        JsonObject numericInput = new JsonObject();
        numericInput.addProperty("token", 123);
        try {
            WebJson.text(numericInput, "token", "");
            fail("Untrusted request strings must still reject numbers");
        } catch (WebFailure failure) {
            assertEquals("invalid_request", failure.getMessage());
        }
        // Removing the server renderer must not invalidate identities or previously uploaded disk caches.
        WebPresentation.stop();
        WebCatalog.clear();
        start(player, new Object());
        JsonObject restored = lookup(player, WebCatalog.describe(stack, 12234));
        assertEquals(cached.get("presentationKey"), restored.get("presentationKey"));
        assertEquals(cached.get("name"), restored.get("name"));
        assertEquals(cached.get("icon"), restored.get("icon"));
        assertArrayEquals(
            png,
            WebPresentation.image(player, PresentationData.hash(png))
                .get(5, TimeUnit.SECONDS));
    }

    @Test
    public void pollingResendsAnUnacknowledgedImageTaskInsteadOfBlockingForTwoMinutes() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        Fluid fluid = new Fluid("web_retry_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        lookup(player, WebCatalog.describe(new FluidStack(fluid, 1000), 1));
        JsonObject assigned = game(player, connection, command("poll"), new byte[0]).getAsJsonObject("task");
        assertNotNull(assigned);
        // The client timed out or discarded a reply, then performed its usual hello/poll recovery.
        game(player, connection, command("hello"), new byte[0]);
        JsonObject resumed = game(player, connection, command("poll"), new byte[0]).getAsJsonObject("task");
        assertNotNull("The outstanding lease must be recoverable on the same connection", resumed);
        assertEquals(assigned.get("token"), resumed.get("token"));
        byte[] png = PresentationCacheTest.png(0xff22aabb);
        assertTrue(game(player, connection, begin(resumed, png, "恢复上传"), new byte[0]).has("upload"));
        JsonObject chunk = command("chunk");
        chunk.add("token", resumed.get("token"));
        chunk.addProperty("offset", 0);
        assertTrue(game(player, connection, chunk, png).has("done"));
    }

    @Test
    public void reclaimedImageCanBeRequestedAgainOnSameConnectionAndOptOutStillPersists() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        byte[][] images = { PresentationCacheTest.png(0xff1155aa), PresentationCacheTest.png(0xff2266bb),
            PresentationCacheTest.png(0xff3377cc) };
        long capacity = Arrays.stream(images)
            .mapToLong(image -> image.length)
            .max()
            .getAsLong() * 2;
        java.lang.reflect.Field active = WebPresentation.class.getDeclaredField("active");
        active.setAccessible(true);
        java.lang.reflect.Field cache = WebPresentation.class.getDeclaredField("cache");
        cache.setAccessible(true);
        cache.set(
            active.get(null),
            new PresentationCache(
                temporary.getRoot()
                    .toPath(),
                capacity,
                100));
        enable(player, connection, true);
        JsonObject first = null;
        for (int i = 0; i < images.length; i++) {
            Fluid fluid = new Fluid("web_reclaimed_" + UUID.randomUUID());
            FluidRegistry.registerFluid(fluid);
            JsonObject item = WebCatalog.describe(new FluidStack(fluid, 1000), 1);
            if (i == 0) first = item;
            lookup(player, item);
            JsonObject task = game(player, connection, command("poll"), new byte[0]).getAsJsonObject("task");
            assertNotNull(task);
            assertTrue(game(player, connection, begin(task, images[i], "中文物品" + i), new byte[0]).has("upload"));
            JsonObject chunk = command("chunk");
            chunk.add("token", task.get("token"));
            chunk.addProperty("offset", 0);
            assertTrue(game(player, connection, chunk, images[i]).has("done"));
        }
        JsonObject missing = lookup(player, first);
        assertEquals(
            "中文物品0",
            missing.get("name")
                .getAsString());
        assertEquals(
            "",
            missing.get("icon")
                .getAsString());
        JsonObject task = game(player, connection, command("poll"), new byte[0]).getAsJsonObject("task");
        assertNotNull("Reclamation must not leave the item permanently marked checked", task);
        assertEquals(first.get("presentationKey"), task.get("presentationKey"));
        assertTrue(game(player, connection, begin(task, images[0], "中文物品0"), new byte[0]).has("upload"));
        JsonObject chunk = command("chunk");
        chunk.add("token", task.get("token"));
        chunk.addProperty("offset", 0);
        assertTrue(game(player, connection, chunk, images[0]).has("done"));
        lookup(player, first);
        assertArrayEquals(
            images[0],
            WebPresentation.image(player, PresentationData.hash(images[0]))
                .get(5, TimeUnit.SECONDS));
        enable(player, connection, false);
        WebPresentation.stop();
        start(player, new Object());
        assertFalse(
            game(player, new Object(), command("hello"), new byte[0]).get("enabled")
                .getAsBoolean());
    }

    @Test
    public void transientRenderFailuresAreRetriedWithABoundAndDoNotBlockOtherIcons() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        enable(player, connection, true);
        Fluid fluid = new Fluid("web_render_retry_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        JsonObject item = WebCatalog.describe(new FluidStack(fluid, 1000), 1);
        lookup(player, item);
        for (int attempt = 1; attempt <= 3; attempt++) {
            JsonObject task = game(player, connection, command("poll"), new byte[0]).getAsJsonObject("task");
            assertNotNull("A transient native render failure must be retried", task);
            JsonObject failed = command("fail");
            failed.add("token", task.get("token"));
            game(player, connection, failed, new byte[0]);
            assertFalse(
                "Never retry a broken renderer in a tight loop",
                game(player, connection, command("poll"), new byte[0]).has("task"));
            java.lang.reflect.Field active = WebPresentation.class.getDeclaredField("active");
            active.setAccessible(true);
            Object service = active.get(null);
            java.lang.reflect.Field providers = WebPresentation.class.getDeclaredField("providers");
            providers.setAccessible(true);
            Object provider = ((java.util.Map<?, ?>) providers.get(service)).get(player);
            java.lang.reflect.Field retry = provider.getClass()
                .getDeclaredField("retryAfter");
            retry.setAccessible(true);
            ((java.util.Map<?, ?>) retry.get(provider)).clear();
        }
        lookup(player, item);
        assertFalse(
            "Stop retrying after three failures until reconnect",
            game(player, connection, command("poll"), new byte[0]).has("task"));
        Fluid other = new Fluid("web_render_next_" + UUID.randomUUID());
        FluidRegistry.registerFluid(other);
        lookup(player, WebCatalog.describe(new FluidStack(other, 1000), 1));
        assertNotNull(game(player, connection, command("poll"), new byte[0]).getAsJsonObject("task"));
    }

    @Test
    public void demandDrivenUploadDeduplicatesUntilReconnectAndReusesPngOnTextChange() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        start(player, connection);
        assertFalse(
            game(player, connection, command("hello"), new byte[0]).get("enabled")
                .getAsBoolean());
        enable(player, connection, true);
        Fluid fluid = new Fluid("webtest_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        JsonObject item = WebCatalog.describe(new FluidStack(fluid, 1000), 9000);
        JsonObject first = lookup(player, item);
        assertEquals(
            "",
            first.get("icon")
                .getAsString());
        JsonObject task = game(player, connection, command("poll"), new byte[0]).getAsJsonObject("task");
        assertEquals(
            fluid.getName(),
            task.get("fluid")
                .getAsString());
        byte[] png = PresentationCacheTest.png(0xff00ffff);
        assertTrue(
            game(player, connection, begin(task, png, "客户端中文流体"), new byte[0]).get("upload")
                .getAsBoolean());
        JsonObject chunk = command("chunk");
        chunk.add("token", task.get("token"));
        chunk.addProperty("offset", 0);
        assertTrue(
            game(player, connection, chunk, png).get("done")
                .getAsBoolean());
        for (int repeat = 0; repeat < 4; repeat++) {
            JsonObject row = lookup(player, item);
            assertEquals(
                "客户端中文流体",
                row.get("name")
                    .getAsString());
            assertFalse(game(player, connection, command("poll"), new byte[0]).has("task"));
        }
        assertArrayEquals(
            png,
            WebPresentation.image(player, PresentationData.hash(png))
                .get(5, TimeUnit.SECONDS));
        WebPresentation.disconnect(player, connection);
        Object nextConnection = new Object();
        assertFalse(
            "No history scan on reconnect",
            game(player, nextConnection, command("poll"), new byte[0]).has("task"));
        lookup(player, item);
        task = game(player, nextConnection, command("poll"), new byte[0]).getAsJsonObject("task");
        JsonObject reused = game(player, nextConnection, begin(task, png, "名称已更新"), new byte[0]);
        assertTrue(
            reused.get("done")
                .getAsBoolean());
        assertFalse(reused.has("upload"));
        assertEquals(
            "名称已更新",
            lookup(player, item).get("name")
                .getAsString());
    }

    @Test
    public void privateNbtIsNotDispatchedToStrangersAndOwnPresentationWinsOnlyWhenEnabled() throws Exception {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        Object a = new Object(), b = new Object();
        start(owner, a);
        enable(owner, a, true);
        enable(other, b, true);
        Fluid fluid = new Fluid("webprivate_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("secret", "private");
        JsonObject item = WebCatalog.describe(new FluidStack(fluid, 1000, tag), 1);
        lookup(owner, item);
        assertFalse(game(other, b, command("poll"), new byte[0]).has("task"));
        JsonObject task = game(owner, a, command("poll"), new byte[0]).getAsJsonObject("task");
        assertTrue(task.has("nbt"));
        byte[] png = PresentationCacheTest.png(0xffaaaa00);
        game(owner, a, begin(task, png, "私人物品"), new byte[0]);
        JsonObject chunk = command("chunk");
        chunk.add("token", task.get("token"));
        chunk.addProperty("offset", 0);
        game(owner, a, chunk, png);
        assertEquals(
            "私人物品",
            lookup(owner, item).get("name")
                .getAsString());
        enable(owner, a, false);
        assertEquals(
            "",
            lookup(owner, item).get("icon")
                .getAsString());
        JsonObject unapproved = new JsonObject();
        JsonArray keys = new JsonArray();
        keys.add(item.get("presentationKey"));
        unapproved.add("keys", keys);
        assertEquals(
            0,
            WebPresentation.request(other, unapproved)
                .getAsJsonArray("items")
                .size());
        assertTrue(
            WebPresentation.image(other, PresentationData.hash(png))
                .isCompletedExceptionally());
        assertEquals(
            "presentation_disabled",
            game(owner, a, command("poll"), new byte[0]).get("error")
                .getAsString());
    }

    @Test
    public void disabledOwnSourceUsesAnotherProviderAndEnablingRestoresPersonalAppearance() throws Exception {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        Object a = new Object(), b = new Object();
        start(owner, a);
        enable(owner, a, true);
        enable(other, b, true);
        Fluid fluid = new Fluid("websources_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        JsonObject item = WebCatalog.describe(new FluidStack(fluid, 1000), 1);
        lookup(owner, item);
        JsonObject task = game(owner, a, command("poll"), new byte[0]).getAsJsonObject("task");
        byte[] png = PresentationCacheTest.png(0xffeeee00);
        game(owner, a, begin(task, png, "自己的材质"), new byte[0]);
        JsonObject chunk = command("chunk");
        chunk.add("token", task.get("token"));
        chunk.addProperty("offset", 0);
        game(owner, a, chunk, png);
        assertFalse(game(other, b, command("poll"), new byte[0]).has("task"));
        enable(owner, a, false);
        assertEquals(
            "",
            lookup(owner, item).get("icon")
                .getAsString());
        task = game(other, b, command("poll"), new byte[0]).getAsJsonObject("task");
        assertNotNull(task);
        assertTrue(
            game(other, b, begin(task, png, "其他玩家的材质"), new byte[0]).get("done")
                .getAsBoolean());
        assertEquals(
            "其他玩家的材质",
            lookup(owner, item).get("name")
                .getAsString());
        enable(owner, a, true);
        assertEquals(
            "自己的材质",
            lookup(owner, item).get("name")
                .getAsString());
        assertEquals(
            "其他玩家的材质",
            lookup(other, item).get("name")
                .getAsString());
        assertEquals(
            "自己的材质",
            lookup(UUID.randomUUID(), item).get("name")
                .getAsString());
    }
}
