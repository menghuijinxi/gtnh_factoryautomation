package dev.gtnh.factoryautomation.client;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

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

import dev.gtnh.factoryautomation.network.WebPresentationNetwork;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebPresentation;
import dev.gtnh.portprobe.api.web.WebPresentationTest;
import dev.gtnh.webaccount.PresentationData;
import gregtech.api.interfaces.IOreMaterial;
import gregtech.common.fluid.GTFluidBuilder;

/** Exercise the actual client scheduler, server demand queue, disk cache and authorized webpage lookup. */
public class WebPresentationRoundTripTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    @BeforeClass
    public static void nativeRegistries() throws Exception {
        WebPresentationTest.vanillaFluidFixture();
    }

    @After
    public void stop() {
        WebPresentation.stop();
        WebCatalog.clear();
    }

    @Test
    public void nativeFluidGroupsReachTheWebCatalogThroughTextUploadsWithoutPublishingPrivateVariants()
        throws Exception {
        Class<?> collapsible = Class.forName("codechicken.nei.CollapsibleItems");
        java.lang.reflect.Field groupsField = collapsible.getDeclaredField("groups");
        groupsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<Object> groups = (List<Object>) groupsField.get(null);
        List<Object> saved = new ArrayList<>(groups);
        gregtech.api.enums.ItemList display = gregtech.api.enums.ItemList.Display_Fluid;
        java.lang.reflect.Field stackField = display.getClass()
            .getDeclaredField("mStack");
        java.lang.reflect.Field unsetField = display.getClass()
            .getDeclaredField("mHasNotBeenSet");
        stackField.setAccessible(true);
        unsetField.setAccessible(true);
        Object savedStack = stackField.get(display), savedUnset = unsetField.get(display);
        java.lang.reflect.Field featherField = net.minecraft.init.Items.class.getDeclaredField("feather");
        Object savedFeather = featherField.get(null);
        try {
            net.minecraft.item.Item representation = new net.minecraft.item.Item().setHasSubtypes(true);
            java.lang.reflect.Method register = net.minecraft.item.Item.itemRegistry.getClass()
                .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(
                net.minecraft.item.Item.itemRegistry,
                31977,
                "native_group:fluid_" + UUID.randomUUID(),
                representation);
            if (savedFeather == null) setStatic(featherField, new net.minecraft.item.Item());
            stackField.set(display, new net.minecraft.item.ItemStack(representation));
            unsetField.set(display, false);
            groups.clear();
            groups.add(nativeGroup(stack -> stack.getItem() == representation, "native-fluid-display", "\u6d41\u4f53"));
            collapsible.getMethod("clearCache")
                .invoke(null);
            for (int i = 0; i < 3; i++) {
                final String name = i == 0 ? "\u6c1f\u5316\u6c22" : i == 1 ? "\u516d\u6c1f\u5316\u786b" : "\u6c34";
                Fluid fluid = new Fluid("native_group_" + i + "_" + UUID.randomUUID()) {

                    @Override
                    public String getLocalizedName(FluidStack stack) {
                        return name;
                    }
                };
                FluidRegistry.registerFluid(fluid);
                WebCatalog.key(new FluidStack(fluid, 1000));
                net.minecraft.nbt.NBTTagCompound privateTag = new net.minecraft.nbt.NBTTagCompound();
                privateTag.setString("Owner", "private-owner");
                WebCatalog.key(new FluidStack(fluid, 1000, privateTag));
            }
            UUID player = UUID.randomUUID();
            Object connection = new Object();
            WebPresentation.start(
                temporary.getRoot()
                    .toPath());
            long deadline = System.currentTimeMillis() + 5000;
            while (command(player, connection, "{\"action\":\"hello\"}").has("error")) {
                assertTrue(System.currentTimeMillis() < deadline);
                Thread.sleep(5);
            }
            command(player, connection, "{\"action\":\"toggle\",\"enabled\":true}");
            command(player, connection, "{\"action\":\"hello\",\"textSync\":true}");
            JsonObject batch = command(player, connection, "{\"action\":\"poll\"}");
            JsonArray texts = new JsonArray();
            for (com.google.gson.JsonElement value : batch.getAsJsonArray("texts")) {
                JsonObject task = value.getAsJsonObject();
                assertFalse("Private NBT must not reach the bulk text provider", task.has("nbt"));
                net.minecraft.item.ItemStack nativeDisplay = gregtech.api.util.GTUtility.getFluidDisplayStack(
                    new FluidStack(
                        FluidRegistry.getFluid(
                            task.get("fluid")
                                .getAsString()),
                        1000),
                    false);
                assertSame(representation, nativeDisplay.getItem());
                PresentationData data = new NativePresentationText(task).data;
                assertFalse("Use the actual GT fluid display stack in the native NEI filter", data.groupId.isEmpty());
                JsonObject row = data.json();
                row.add("presentationKey", task.get("presentationKey"));
                row.addProperty("textHash", data.textHash);
                texts.add(row);
            }
            assertEquals(3, texts.size());
            JsonObject upload = new JsonObject();
            upload.addProperty("action", "texts");
            upload.add("token", batch.get("textToken"));
            CompletableFuture<String> received = new CompletableFuture<>();
            WebPresentation.gameRequest(
                player,
                connection,
                upload.toString(),
                texts.toString()
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8),
                received::complete);
            assertFalse(
                new JsonParser().parse(received.get(5, TimeUnit.SECONDS))
                    .getAsJsonObject()
                    .has("error"));
            for (UUID viewer : new UUID[] { player, UUID.randomUUID() }) {
                WebPresentation.enter(viewer);
                try {
                    JsonObject input = new JsonObject();
                    input.addProperty("type", "all");
                    input.addProperty("q", "\u6c1f");
                    input.addProperty("grouped", "true");
                    JsonObject results = WebCatalog.search(input);
                    assertEquals(
                        1,
                        results.get("total")
                            .getAsInt());
                    assertEquals(
                        2,
                        results.get("matchedTotal")
                            .getAsInt());
                    JsonObject group = results.getAsJsonArray("items")
                        .get(0)
                        .getAsJsonObject()
                        .getAsJsonObject("catalogGroup");
                    assertEquals(
                        "\u6d41\u4f53",
                        group.get("name")
                            .getAsString());
                    input.add("group", group.get("id"));
                    JsonArray members = WebCatalog.search(input)
                        .getAsJsonArray("items");
                    assertEquals(2, members.size());
                    for (com.google.gson.JsonElement member : members) {
                        assertTrue(
                            member.getAsJsonObject()
                                .get("fluid")
                                .getAsBoolean());
                        assertFalse(
                            member.getAsJsonObject()
                                .get("tagged")
                                .getAsBoolean());
                    }
                } finally {
                    WebPresentation.leave();
                }
            }
        } finally {
            stackField.set(display, savedStack);
            unsetField.set(display, savedUnset);
            if (savedFeather == null) setStatic(featherField, null);
            groups.clear();
            groups.addAll(saved);
            collapsible.getMethod("clearCache")
                .invoke(null);
        }
    }

    private static void setStatic(java.lang.reflect.Field field, Object value) throws Exception {
        Class<?> type = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field singleton = type.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        Object unsafe = singleton.get(null);
        Object base = type.getMethod("staticFieldBase", java.lang.reflect.Field.class)
            .invoke(unsafe, field);
        long offset = (Long) type.getMethod("staticFieldOffset", java.lang.reflect.Field.class)
            .invoke(unsafe, field);
        type.getMethod("putObject", Object.class, long.class, Object.class)
            .invoke(unsafe, base, offset, value);
    }

    private static Object nativeGroup(java.util.function.Predicate<net.minecraft.item.ItemStack> predicate, String guid,
        String name) throws Exception {
        Class<?> type = Class.forName("codechicken.nei.CollapsibleItems$GroupItem");
        java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object group = constructor.newInstance();
        Class<?> filter = Class.forName("codechicken.nei.api.ItemFilter");
        Object matches = java.lang.reflect.Proxy.newProxyInstance(
            filter.getClassLoader(),
            new Class<?>[] { filter },
            (proxy, method, args) -> predicate.test((net.minecraft.item.ItemStack) args[0]));
        java.lang.reflect.Method setFilter = type.getMethod("setFilter", filter, String.class);
        setFilter.setAccessible(true);
        setFilter.invoke(group, matches, guid);
        java.lang.reflect.Field displayName = type.getField("displayName");
        displayName.setAccessible(true);
        displayName.set(group, name);
        return group;
    }

    @Test
    public void gasNamesReachSearchWithoutWaitingForTheItemCatalog() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        WebPresentation.start(
            temporary.getRoot()
                .toPath());
        long deadline = System.currentTimeMillis() + 5000;
        while (command(player, connection, "{\"action\":\"hello\"}").has("error")) {
            assertTrue(System.currentTimeMillis() < deadline);
            Thread.sleep(5);
        }
        command(player, connection, "{\"action\":\"toggle\",\"enabled\":true}");
        command(player, connection, "{\"action\":\"hello\",\"textSync\":true}");
        net.minecraft.item.Item item = new net.minecraft.item.Item().setHasSubtypes(true);
        java.lang.reflect.Method register = net.minecraft.item.Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(net.minecraft.item.Item.itemRegistry, 31987, "gas_search:backlog_" + UUID.randomUUID(), item);
        for (int i = 0; i < 256; i++) WebCatalog.key(new net.minecraft.item.ItemStack(item, 1, i));
        boolean[] clientLanguage = { false };
        IOreMaterial material = (IOreMaterial) java.lang.reflect.Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IOreMaterial.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("getDefaultLocalName")) return "Fluorine";
                if (method.getName()
                    .equals("getLocalizedName")) return clientLanguage[0] ? "\u6c1f" : "Fluorine";
                throw new UnsupportedOperationException(method.getName());
            });
        Fluid gas = (Fluid) new GTFluidBuilder("fluorine_search_" + UUID.randomUUID()).withDefaultLocalName("Fluorine")
            .withStateAndTemperature(gregtech.api.enums.FluidState.GAS, 300)
            .build();
        ((gregtech.common.fluid.GTFluid) gas).addLocalizedName(material);
        gas.setGaseous(true);
        FluidRegistry.registerFluid(gas);
        FluidStack stack = new FluidStack(gas, 1000);
        String key = WebCatalog.key(stack);
        JsonObject descriptor = WebCatalog.presentationTask(key);
        JsonObject search = new JsonObject();
        search.addProperty("type", "all");
        search.addProperty("q", "fluorine");
        assertEquals(
            1,
            WebCatalog.search(search)
                .get("total")
                .getAsInt());
        search.addProperty("q", "\u6c1f");
        assertEquals(
            0,
            WebCatalog.search(search)
                .get("total")
                .getAsInt());
        clientLanguage[0] = true;
        assertEquals("\u6c1f", new NativePresentationText(descriptor).data.name);
        clientLanguage[0] = false;
        JsonObject batch = command(player, connection, "{\"action\":\"poll\"}");
        JsonArray rows = new JsonArray();
        boolean includedGas = false;
        for (com.google.gson.JsonElement value : batch.getAsJsonArray("texts")) {
            JsonObject task = value.getAsJsonObject();
            if (!task.has("fluid")) continue;
            includedGas = true;
            clientLanguage[0] = true;
            PresentationData text = new NativePresentationText(task).data;
            clientLanguage[0] = false;
            JsonObject row = text.json();
            row.add("presentationKey", task.get("presentationKey"));
            row.addProperty("textHash", text.textHash);
            rows.add(row);
        }
        assertTrue("Gas text must not wait behind every ordinary item", includedGas);
        JsonObject upload = new JsonObject();
        upload.addProperty("action", "texts");
        upload.add("token", batch.get("textToken"));
        CompletableFuture<String> received = new CompletableFuture<>();
        WebPresentation.gameRequest(
            player,
            connection,
            upload.toString(),
            rows.toString()
                .getBytes(java.nio.charset.StandardCharsets.UTF_8),
            received::complete);
        assertFalse(
            new JsonParser().parse(received.get(5, TimeUnit.SECONDS))
                .getAsJsonObject()
                .has("error"));
        WebPresentation.enter(player);
        try {
            for (String query : new String[] { "\u6c1f", "fu", "fluorine" }) {
                JsonObject input = new JsonObject();
                input.addProperty("type", "all");
                input.addProperty("q", query);
                JsonArray results = WebCatalog.search(input)
                    .getAsJsonArray("items");
                assertEquals(query, 1, results.size());
                assertEquals(
                    key,
                    results.get(0)
                        .getAsJsonObject()
                        .get("presentationKey")
                        .getAsString());
            }
        } finally {
            WebPresentation.leave();
        }
    }

    @Test
    public void busyUploadRecoversAndWebpageReceivesTheActualCachedImageBeforeSwitchingOff() throws Exception {
        UUID player = UUID.randomUUID();
        Object connection = new Object();
        WebPresentation.start(
            temporary.getRoot()
                .toPath());
        long deadline = System.currentTimeMillis() + 5000;
        while (command(player, connection, "{\"action\":\"hello\"}").has("error")) {
            assertTrue("Cache must initialize", System.currentTimeMillis() < deadline);
            Thread.sleep(5);
        }
        command(player, connection, "{\"action\":\"toggle\",\"enabled\":true}");
        Fluid fluid = new Fluid("web_roundtrip_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        JsonObject item = WebCatalog.describe(new FluidStack(fluid, 1000), 1);
        WebPresentation.authorize(player, item);
        JsonObject query = new JsonObject();
        JsonArray keys = new JsonArray();
        keys.add(item.get("presentationKey"));
        query.add("keys", keys);
        WebPresentation.request(player, query);

        long[] now = { 100000 };
        boolean[] busy = { true };
        List<String> actions = new ArrayList<>();
        WebPresentationClient[] reference = new WebPresentationClient[1];
        reference[0] = new WebPresentationClient(packet -> {
            JsonObject input = new JsonParser().parse(packet.payload)
                .getAsJsonObject();
            String action = input.get("action")
                .getAsString();
            actions.add(action);
            // Explicitly exercise the compatibility path; negotiated parallel lanes have separate coverage.
            if (action.equals("hello")) {
                input.addProperty("pipeline", false);
                packet.payload = input.toString();
            }
            if (action.equals("begin") && busy[0]) {
                busy[0] = false;
                reference[0].accept(
                    new WebPresentationNetwork.Packet(
                        packet.sequence,
                        "{\"error\":\"presentation_busy\"}",
                        new byte[0]));
            } else WebPresentation.gameRequest(
                player,
                connection,
                packet.payload,
                packet.data,
                reply -> reference[0].accept(new WebPresentationNetwork.Packet(packet.sequence, reply, new byte[0])));
        },
            () -> now[0],
            descriptor -> new PresentationData("原生中文流体", Collections.singletonList("客户端描述")),
            Runnable::run);
        WebPresentationClient client = reference[0];
        client.advance();
        client.advance();
        now[0] += 500;
        client.advance();
        client.advance();
        client.encodeImage(
            new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB),
            new PresentationData("原生中文流体", Collections.singletonList("客户端描述")));
        client.advance();
        client.advance();
        now[0] += 1000;
        client.advance();
        client.advance();
        JsonObject shown;
        deadline = System.currentTimeMillis() + 5000;
        do {
            client.advance();
            shown = WebPresentation.request(player, query)
                .getAsJsonArray("items")
                .get(0)
                .getAsJsonObject();
            if (!shown.get("icon")
                .getAsString()
                .isEmpty()) break;
            assertTrue("The requested icon must finish without reconnecting", System.currentTimeMillis() < deadline);
            Thread.sleep(5);
        } while (true);
        assertEquals(2, Collections.frequency(actions, "begin"));
        assertEquals(
            "原生中文流体",
            shown.get("name")
                .getAsString());
        assertEquals(
            "客户端描述",
            shown.getAsJsonArray("description")
                .get(0)
                .getAsString());
        String hash = shown.get("icon")
            .getAsString()
            .substring("/api/v1/icons/".length());
        assertEquals(
            hash,
            PresentationData.hash(
                WebPresentation.image(player, hash)
                    .get(5, TimeUnit.SECONDS)));
        client.requestToggle();
        deadline = System.currentTimeMillis() + 5000;
        do {
            client.advance();
            if (client.canToggle()) break;
            assertTrue("Disabling must finish while data is synchronizing", System.currentTimeMillis() < deadline);
            Thread.sleep(5);
        } while (true);
        assertFalse(
            command(player, connection, "{\"action\":\"hello\"}").get("enabled")
                .getAsBoolean());
    }

    private static JsonObject command(UUID player, Object connection, String payload) throws Exception {
        CompletableFuture<String> reply = new CompletableFuture<>();
        WebPresentation.gameRequest(player, connection, payload, new byte[0], reply::complete);
        return new JsonParser().parse(reply.get(5, TimeUnit.SECONDS))
            .getAsJsonObject();
    }
}
