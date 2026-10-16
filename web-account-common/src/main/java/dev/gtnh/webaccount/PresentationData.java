package dev.gtnh.webaccount;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Content identity shared by the two existing mods; contains no game or rendering classes. */
public final class PresentationData {

    public static final int MAX_PNG = 131072;
    public static final int CHUNK = 16384;
    public final String name;
    public final List<String> description;
    public final String groupId;
    public final String groupName;
    public final String textHash;

    public PresentationData(String name, List<String> description) {
        this(name, description, "", "");
    }

    public PresentationData(String name, List<String> description, String groupId, String groupName) {
        this.name = clean(name, 256);
        this.groupId = clean(groupId, 64);
        this.groupName = clean(groupName, 256);
        if (!this.groupId.isEmpty() && !validHash(this.groupId) || this.groupId.isEmpty() && !this.groupName.isEmpty())
            throw new IllegalArgumentException("invalid_presentation");
        if (this.name.isEmpty() || description.size() > 24) throw new IllegalArgumentException("invalid_presentation");
        List<String> lines = new ArrayList<>();
        for (String line : description) lines.add(clean(line, 256));
        this.description = java.util.Collections.unmodifiableList(lines);
        String json = json().toString();
        if (json.getBytes(StandardCharsets.UTF_8).length > 6144)
            throw new IllegalArgumentException("invalid_presentation");
        textHash = hash(json.getBytes(StandardCharsets.UTF_8));
    }

    public JsonObject json() {
        JsonObject value = new JsonObject();
        value.addProperty("name", name);
        JsonArray lines = new JsonArray();
        for (String line : description) lines.add(new com.google.gson.JsonPrimitive(line));
        value.add("description", lines);
        if (!groupId.isEmpty()) {
            value.addProperty("groupId", groupId);
            value.addProperty("groupName", groupName);
        }
        return value;
    }

    public static PresentationData parse(JsonObject value) {
        List<String> lines = new ArrayList<>();
        for (com.google.gson.JsonElement line : value.getAsJsonArray("description")) lines.add(line.getAsString());
        return new PresentationData(
            value.get("name")
                .getAsString(),
            lines,
            value.has("groupId") ? value.get("groupId")
                .getAsString() : "",
            value.has("groupName") ? value.get("groupName")
                .getAsString() : "");
    }

    public static boolean validHash(String value) {
        return value != null && value.matches("[a-f0-9]{64}");
    }

    public static String hash(byte[] content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(content);
            char[] alphabet = "0123456789abcdef".toCharArray(), value = new char[digest.length * 2];
            for (int i = 0; i < digest.length; i++) {
                value[i * 2] = alphabet[(digest[i] >>> 4) & 15];
                value[i * 2 + 1] = alphabet[digest[i] & 15];
            }
            return new String(value);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String clean(String value, int limit) {
        if (value == null || value.length() > limit) throw new IllegalArgumentException("invalid_presentation");
        return value.replaceAll("§.", "")
            .replaceAll("[\\p{Cntrl}&&[^\\t]]", "")
            .trim();
    }

    private PresentationData() {
        throw new AssertionError();
    }
}
