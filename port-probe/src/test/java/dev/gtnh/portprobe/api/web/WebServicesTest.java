package dev.gtnh.portprobe.api.web;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

import org.junit.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

public class WebServicesTest {

    @Test
    public void chinesePinyinInitialMixedPolyphonicAndAccents() {
        for (String query : new String[] { "青铜", "qingtongfen", "qtf", "QĪNG TÓNG FĚN", "青tongf", "qt粉" })
            assertTrue(query, WebSearch.matches("青铜粉 gregtech:meta", query));
        assertTrue(WebSearch.matches("铝锭", "lǚding"));
        assertTrue(WebSearch.matches("铝锭", "ld"));
        assertTrue(WebSearch.matches("重型机器", "zhongxingjiqi"));
        assertTrue(WebSearch.matches("重型机器", "chongxingjiqi"));
        assertTrue(WebSearch.matches("ME 存储元件 64K", "meccyj64k"));
        assertFalse(WebSearch.matches("铜锭", "tiefen"));
        assertFalse(WebSearch.matches("minecraft:stone", "青铜"));
    }

    @Test
    public void nativeTooltipMakesEnglishNamedMachinesSearchableByChineseAndPinyin() {
        JsonObject item = new JsonObject();
        item.addProperty("name", "Advanced Circuit Assembly Line");
        item.addProperty("registry", "fixture:machines");
        item.addProperty("mod", "fixturemod");
        item.addProperty("meta", 123);
        item.addProperty("search", "Advanced Circuit Assembly Line fixture:machines 123");
        JsonArray description = new JsonArray();
        description.add(new com.google.gson.JsonPrimitive("机器类型：§e电路装配线§r"));
        description.add(new com.google.gson.JsonPrimitive("允许使用样板输入合成"));
        item.add("description", description);
        String unchanged = item.toString();
        for (String query : new String[] { "电路装配", "dianluzhuangp", "dlzpx", "电路zhuangpei", "ADVANCED",
            "fixture:machines", "fixturemod", "123", "样板输入", "" }) assertTrue(query, WebCatalog.matches(item, query));
        assertFalse(WebCatalog.matches(item, "化学反应釜"));
        assertEquals(unchanged, item.toString());
        item.remove("description");
        assertFalse(WebCatalog.matches(item, "电路装配"));
        assertTrue(WebCatalog.matches(item, "advanced"));
        assertTrue(WebCatalog.matches(new JsonObject(), ""));
    }

    @Test
    public void nbtOrderDoesNotChangeIdentityButListsAndTypesDo() throws Exception {
        java.lang.reflect.Method canonical = WebCatalog.class
            .getDeclaredMethod("canonical", net.minecraft.nbt.NBTBase.class);
        canonical.setAccessible(true);
        NBTTagCompound a = new NBTTagCompound(), b = new NBTTagCompound();
        a.setInteger("x", 3);
        a.setString("y", "a;b");
        b.setString("y", "a;b");
        b.setInteger("x", 3);
        assertEquals(canonical.invoke(null, a), canonical.invoke(null, b));
        b.setLong("x", 3);
        assertNotEquals(canonical.invoke(null, a), canonical.invoke(null, b));
        NBTTagList one = new NBTTagList(), two = new NBTTagList();
        one.appendTag(new NBTTagString("a"));
        one.appendTag(new NBTTagString("b"));
        two.appendTag(new NBTTagString("b"));
        two.appendTag(new NBTTagString("a"));
        assertNotEquals(canonical.invoke(null, one), canonical.invoke(null, two));
        NBTTagList crafted = new NBTTagList();
        crafted.appendTag(new NBTTagString("a\";8:\"b"));
        assertNotEquals(canonical.invoke(null, one), canonical.invoke(null, crafted));
    }

    @Test
    public void permissionsAndSessionRecheckedWhenQueuedWorkActuallyRuns() throws Exception {
        WebPlatform.clear();
        UUID owner = UUID.randomUUID();
        AtomicBoolean allowed = new AtomicBoolean(true), session = new AtomicBoolean(true);
        WebUser user = new WebUser(owner, "test");
        String type = "test:" + owner;
        WebPlatform.register(new WebDeviceProvider() {

            public String type() {
                return type;
            }

            public JsonObject schema() {
                return new JsonObject();
            }

            public JsonArray devices(WebUser viewer) {
                JsonArray out = new JsonArray();
                if (allowed.get() && owner.equals(viewer.uuid)) {
                    JsonObject row = new JsonObject();
                    row.addProperty("id", "device");
                    out.add(row);
                }
                return out;
            }

            public JsonObject view(WebUser viewer, String device, String view, JsonObject input) {
                JsonObject out = new JsonObject();
                out.addProperty("ok", true);
                return out;
            }

            public JsonObject action(WebUser viewer, String device, String action, JsonObject input) {
                return view(viewer, device, action, input);
            }
        });
        CompletableFuture<JsonObject> call = WebPlatform
            .request(user, "/api/v1/devices/device/views/state", new JsonObject(), false, session::get);
        assertFalse(call.isDone());
        allowed.set(false);
        WebPlatform.pump();
        assertTrue(call.isCompletedExceptionally());
        allowed.set(true);
        call = WebPlatform.request(user, "/api/v1/devices/device/actions/change", new JsonObject(), true, session::get);
        session.set(false);
        WebPlatform.pump();
        assertTrue(call.isCompletedExceptionally());
        session.set(true);
        call = WebPlatform.request(user, "/api/v1/devices/device/views/state", new JsonObject(), false, session::get);
        WebPlatform.pump();
        assertTrue(
            call.get()
                .get("ok")
                .getAsBoolean());
        call = WebPlatform.request(user, "/api/v1/devices", new JsonObject(), false, session::get);
        WebPlatform.pump();
        assertEquals(
            type,
            call.get()
                .getAsJsonArray("devices")
                .get(0)
                .getAsJsonObject()
                .get("type")
                .getAsString());
        WebPlatform.registerTeams(null);
        assertTrue(WebPlatform.teamAccess(owner, "", owner));
        assertFalse(WebPlatform.teamAccess(owner, "", UUID.randomUUID()));
        assertFalse(WebPlatform.teamAccess(owner, "team", owner));
        WebPlatform.clear();
    }

    @Test
    public void durableJournalRecoversLatestStateAndReportsFailedWrites() throws Exception {
        Path world = Files.createTempDirectory("web-order-test-");
        try {
            WebOrders.start(world);
            JsonObject order = new JsonObject();
            order.addProperty("id", "order");
            order.addProperty("status", "pending");
            WebOrders.write(order)
                .get(5, TimeUnit.SECONDS);
            order.addProperty("status", "running");
            WebOrders.write(order)
                .get(5, TimeUnit.SECONDS);
            WebOrders.close();
            Path log = world.resolve("data/singleport-web-orders.jsonl");
            long validSize = Files.size(log);
            Files.write(
                log,
                "{\"id\":\"broken".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                java.nio.file.StandardOpenOption.APPEND);
            WebOrders.start(world);
            assertEquals(validSize, Files.size(log));
            assertEquals(
                "running",
                WebOrders.restored()
                    .get("order")
                    .get("status")
                    .getAsString());
            WebOrders.close();
            assertTrue(
                WebOrders.write(order)
                    .isCompletedExceptionally());
        } finally {
            WebOrders.close();
            Files.deleteIfExists(world.resolve("data/singleport-web-orders.jsonl"));
            Files.deleteIfExists(world.resolve("data"));
            Files.deleteIfExists(world);
        }
    }
}
