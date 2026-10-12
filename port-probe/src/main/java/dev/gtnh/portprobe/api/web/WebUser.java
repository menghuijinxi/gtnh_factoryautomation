package dev.gtnh.portprobe.api.web;

import java.util.UUID;

/** Identity is created by the server's authenticated session, never by an HTTP input. */
public final class WebUser {

    public final UUID uuid;
    public final String name;

    public WebUser(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }
}
