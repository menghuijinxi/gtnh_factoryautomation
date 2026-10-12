package dev.gtnh.portprobe.api.web;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public final class WebJson {

    private WebJson() {}

    public static String text(JsonObject object, String key, String fallback) {
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull()) return fallback;
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive()
            .isString()) throw new WebFailure(400, "invalid_request");
        String value = element.getAsString();
        if (value.length() > 256) throw new WebFailure(400, "invalid_request");
        return value;
    }

    public static int integer(JsonObject object, String key, int fallback, int min, int max) {
        try {
            JsonElement element = object.get(key);
            if (element == null) return fallback;
            int value = Integer.parseInt(element.getAsString());
            if (value < min || value > max) throw new NumberFormatException();
            return value;
        } catch (RuntimeException error) {
            throw new WebFailure(400, "invalid_request");
        }
    }

    public static boolean bool(JsonObject object, String key, boolean fallback) {
        JsonElement element = object.get(key);
        if (element == null) return fallback;
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive()
            .isBoolean()) throw new WebFailure(400, "invalid_request");
        return element.getAsBoolean();
    }
}
