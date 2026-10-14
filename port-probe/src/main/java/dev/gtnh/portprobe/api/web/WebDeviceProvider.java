package dev.gtnh.portprobe.api.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** All methods run on the server tick thread. Providers must recheck device and operation permissions. */
public interface WebDeviceProvider {

    String type();

    JsonObject schema();

    JsonArray devices(WebUser user);

    /** Optional bounded dashboard for a type, including the empty state when no devices are attached. */
    default JsonObject overview(WebUser user, JsonObject parameters) throws Exception {
        throw new WebFailure(404, "not_found");
    }

    /** Optional status of devices owned by this player. Never disclose another player's denied devices. */
    default JsonArray diagnostics(WebUser user) {
        return new JsonArray();
    }

    JsonObject view(WebUser user, String device, String view, JsonObject parameters) throws Exception;

    JsonObject action(WebUser user, String device, String action, JsonObject input) throws Exception;
}
