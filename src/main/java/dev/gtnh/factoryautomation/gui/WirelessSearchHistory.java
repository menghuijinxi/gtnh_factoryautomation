package dev.gtnh.factoryautomation.gui;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;

/** Shared client preference, saved when the selector closes instead of writing a file on every key press. */
final class WirelessSearchHistory {

    private final Configuration config;
    private String query = "";

    WirelessSearchHistory(File file) {
        config = file == null ? null : new Configuration(file);
        if (config != null) {
            config.load();
            remember(
                config.get("ui", "wirelessNetworkSearch", "", "Last wireless network search.")
                    .getString());
        }
    }

    String query() {
        return query;
    }

    void remember(String value) {
        StringBuilder clean = new StringBuilder();
        for (int i = 0; value != null && i < value.length() && clean.length() < NetworkDirectory.MAX_NAME; i++) {
            char c = value.charAt(i);
            if (!Character.isISOControl(c) && c != '\u00a7') clean.append(c);
        }
        query = clean.toString();
    }

    void save() {
        if (config == null) return;
        config.get("ui", "wirelessNetworkSearch", "")
            .set(query);
        if (config.hasChanged()) config.save();
    }
}
