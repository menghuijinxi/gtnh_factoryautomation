package dev.gtnh.webshell;

import static org.junit.Assert.*;
import org.json.JSONObject;
import org.junit.Test;

public class ServerRegistryTest {
    @Test public void freshInstallContainsNoServersOrSelection() throws Exception {
        ServerRegistry registry = ServerRegistry.decode("");
        assertTrue(registry.entries().isEmpty());
        assertNull(registry.selected());
        assertEquals(0, new JSONObject(registry.encode()).getJSONArray("servers").length());
    }
    @Test public void switchingAndRestartKeepLastSelectedServer() {
        ServerRegistry registry = new ServerRegistry();
        ServerRegistry.Server first = registry.save(null, "一号服", "one.example.test");
        ServerRegistry.Server second = registry.save(null, "二号服", "two.example.test:25565");
        registry.select(first.id);
        registry.select(second.id);
        ServerRegistry restored = ServerRegistry.decode(registry.encode());
        assertEquals(2, restored.entries().size());
        assertEquals(second.id, restored.selected().id);
        assertEquals("https://two.example.test:25565/", restored.selected().url);
    }
    @Test public void editingSelectedServerKeepsIdentityAndOtherEntries() {
        ServerRegistry registry = new ServerRegistry();
        ServerRegistry.Server first = registry.save(null, "旧名称", "one.example.test");
        ServerRegistry.Server second = registry.save(null, "另一个", "two.example.test");
        registry.select(first.id);
        registry.save(first.id, "新名称", "new.example.test:8080/web");
        assertEquals(first.id, registry.selected().id);
        assertEquals("新名称", registry.selected().name);
        assertEquals(second.url, registry.find(second.id).url);
    }
    @Test public void deletingActiveServerRequiresExplicitNewSelection() {
        ServerRegistry registry = new ServerRegistry();
        ServerRegistry.Server first = registry.save(null, "一号", "one.example.test");
        registry.save(null, "二号", "two.example.test");
        registry.select(first.id);
        registry.remove(first.id);
        assertNull(registry.selected());
        assertNull(ServerRegistry.decode(registry.encode()).selected());
        assertEquals(1, registry.entries().size());
    }
    @Test public void deletingInactiveServerKeepsCurrentSelection() {
        ServerRegistry registry = new ServerRegistry();
        ServerRegistry.Server first = registry.save(null, "一号", "one.example.test");
        ServerRegistry.Server second = registry.save(null, "二号", "two.example.test");
        registry.select(first.id);
        registry.remove(second.id);
        assertEquals(first.id, registry.selected().id);
    }
    @Test public void duplicateNormalizedAddressDoesNotOverwriteServer() {
        ServerRegistry registry = new ServerRegistry();
        registry.save(null, "一号", "example.test");
        assertThrows(IllegalArgumentException.class,
            () -> registry.save(null, "重复", "https://EXAMPLE.TEST:443/"));
        assertEquals(1, registry.entries().size());
    }
    @Test public void damagedSelectionDoesNotPickOrInjectAnyServer() throws Exception {
        ServerRegistry registry = new ServerRegistry();
        registry.save(null, "一号", "example.test");
        JSONObject encoded = new JSONObject(registry.encode()).put("selected", "missing");
        assertNull(ServerRegistry.decode(encoded.toString()).selected());
        assertTrue(ServerRegistry.decode("{broken").entries().isEmpty());
    }
    @Test public void damagedEntryDoesNotDiscardValidOtherServer() throws Exception {
        ServerRegistry registry = new ServerRegistry();
        ServerRegistry.Server server = registry.save(null, "有效", "example.test");
        registry.select(server.id);
        JSONObject encoded = new JSONObject(registry.encode());
        encoded.getJSONArray("servers").put(new JSONObject().put("id", "broken").put("url", "javascript:alert(1)"));
        ServerRegistry restored = ServerRegistry.decode(encoded.toString());
        assertEquals(1, restored.entries().size());
        assertEquals(server.id, restored.selected().id);
    }
    @Test public void failedEditsAreAtomic() {
        ServerRegistry registry = new ServerRegistry();
        ServerRegistry.Server server = registry.save(null, "有效", "example.test");
        registry.select(server.id);
        assertThrows(IllegalArgumentException.class, () -> registry.save(server.id, "名称", "file:///secret"));
        assertEquals(server.url, registry.selected().url);
        assertThrows(IllegalArgumentException.class, () -> registry.save(null, "含\n两\n次换行", "other.test"));
        assertEquals(1, registry.entries().size());
    }
    @Test public void absentNameUsesUserEnteredHost() {
        ServerRegistry registry = new ServerRegistry();
        assertEquals("example.test", registry.save(null, "", "example.test:25565").name);
    }
}
