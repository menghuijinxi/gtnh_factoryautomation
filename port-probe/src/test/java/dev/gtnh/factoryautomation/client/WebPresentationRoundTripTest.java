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
