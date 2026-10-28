package dev.gtnh.factoryautomation.monitor;

import java.util.UUID;

import cpw.mods.fml.common.Loader;

/** null means unavailable, empty team means a confirmed personal scope. */
public final class MonitorTeams {

    public interface Provider {

        String team(UUID player);
    }

    private static Provider provider = player -> "";
    public static long revision;

    public static void init() {
        if (Loader.isModLoaded("serverutilities")) {
            provider = new MonitorServerUtilities();
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(provider);
        }
    }

    public static String scope(UUID player, MonitorData data) {
        if (player == null || player.equals(new UUID(0, 0))) return null;
        try {
            String team = provider.team(player);
            return team == null ? null : team.isEmpty() ? personal(player, data) : "t:" + team;
        } catch (RuntimeException | LinkageError failure) {
            MonitorRuntime.failure("teamLookup", failure);
            return null;
        }
    }

    public static String personal(UUID player, MonitorData data) {
        return "p:" + data.saveId + ":" + player;
    }

    private MonitorTeams() {}
}
