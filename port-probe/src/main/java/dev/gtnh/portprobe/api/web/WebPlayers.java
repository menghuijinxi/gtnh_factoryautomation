package dev.gtnh.portprobe.api.web;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;

import com.mojang.authlib.GameProfile;

/** Current authenticated UUID only. Proxies have no extra operator permissions or player-file loading. */
public final class WebPlayers {

    private static final Map<String, FakePlayer> proxies = new LinkedHashMap<>();

    private WebPlayers() {}

    public static EntityPlayerMP player(WebUser user, WorldServer world) {
        for (Object value : MinecraftServer.getServer()
            .getConfigurationManager().playerEntityList) {
            EntityPlayerMP player = (EntityPlayerMP) value;
            if (user.uuid.equals(player.getUniqueID())) return player;
        }
        String key = user.uuid + ":" + world.provider.dimensionId + ":" + user.name;
        FakePlayer proxy = proxies.get(key);
        if (proxy == null || proxy.worldObj != world) {
            if (proxies.size() >= 256) proxies.remove(
                proxies.keySet()
                    .iterator()
                    .next());
            proxy = new FakePlayer(world, new GameProfile(user.uuid, user.name)) {

                @Override
                public void addChatMessage(IChatComponent message) {}
            };
            proxies.put(key, proxy);
        }
        return proxy;
    }

    public static void clear() {
        proxies.clear();
    }
}
