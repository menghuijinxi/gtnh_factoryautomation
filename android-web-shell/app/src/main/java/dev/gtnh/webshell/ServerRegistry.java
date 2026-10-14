package dev.gtnh.webshell;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** All defaults are empty; only the user's local entries are persisted. */
public final class ServerRegistry {
    public static final class Server {
        public final String id;
        public final String name;
        public final String url;

        private Server(String id, String name, String url) {
            this.id = id;
            this.name = name;
            this.url = url;
        }
    }

    private final List<Server> servers = new ArrayList<>();
    private String selectedId = "";

    public List<Server> entries() { return Collections.unmodifiableList(servers); }
    public Server selected() { return find(selectedId); }
    public Server find(String id) {
        for (Server server : servers) if (server.id.equals(id)) return server;
        return null;
    }

    public Server save(String id, String name, String inputUrl) {
        String url = ServerAddress.normalize(inputUrl);
        String label = name == null ? "" : name.trim();
        if (label.isEmpty()) label = ServerAddress.host(url);
        if (label.length() > 80) throw new IllegalArgumentException("服务器名称不能超过 80 个字");
        if (java.util.regex.Pattern.compile("[\\p{Cntrl}]").matcher(label).find()) {
            throw new IllegalArgumentException("名称不能包含换行或控制字符");
        }
        for (Server existing : servers) {
            if (existing.url.equals(url) && !existing.id.equals(id)) {
                throw new IllegalArgumentException("该网址已经在服务器列表中");
            }
        }
        Server old = find(id);
        if (id != null && old == null) throw new IllegalArgumentException("该服务器已被删除，请重新添加");
        Server server = new Server(old == null ? UUID.randomUUID().toString() : old.id, label, url);
        if (old == null) servers.add(server);
        else servers.set(servers.indexOf(old), server);
        return server;
    }

    public void select(String id) {
        if (find(id) == null) throw new IllegalArgumentException("服务器不存在");
        selectedId = id;
    }

    public void remove(String id) {
        Server server = find(id);
        if (server != null) servers.remove(server);
        if (id.equals(selectedId)) selectedId = "";
    }

    public String encode() {
        try {
            JSONArray entries = new JSONArray();
            for (Server server : servers) {
                entries.put(new JSONObject().put("id", server.id).put("name", server.name).put("url", server.url));
            }
            return new JSONObject().put("version", 1).put("selected", selectedId).put("servers", entries).toString();
        } catch (JSONException ex) {
            throw new IllegalStateException("无法保存服务器列表", ex);
        }
    }

    public static ServerRegistry decode(String stored) {
        ServerRegistry result = new ServerRegistry();
        if (stored == null || stored.isEmpty()) return result;
        try {
            JSONObject data = new JSONObject(stored);
            if (data.optInt("version", 0) != 1) return result;
            JSONArray entries = data.getJSONArray("servers");
            for (int index = 0; index < entries.length(); index++) {
                try {
                    JSONObject entry = entries.getJSONObject(index);
                    String id = UUID.fromString(entry.getString("id")).toString();
                    if (result.find(id) != null) continue;
                    Server saved = result.save(null, entry.getString("name"), entry.getString("url"));
                    result.servers.set(result.servers.indexOf(saved), new Server(id, saved.name, saved.url));
                } catch (JSONException | IllegalArgumentException ignored) {
                    // A damaged entry must not prevent the user from reaching server management.
                }
            }
            String selected = data.optString("selected", "");
            if (result.find(selected) != null) result.selectedId = selected;
        } catch (JSONException ignored) {
            // No server is injected when local storage is missing or damaged.
        }
        return result;
    }
}
