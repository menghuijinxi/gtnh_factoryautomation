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
