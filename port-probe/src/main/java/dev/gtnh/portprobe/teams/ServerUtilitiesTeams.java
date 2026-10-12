package dev.gtnh.portprobe.teams;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import dev.gtnh.portprobe.api.web.WebPlatform;
import serverutils.lib.data.ForgePlayer;
import serverutils.lib.data.ForgeTeam;
import serverutils.lib.data.NBTDataStorage;
import serverutils.lib.data.Universe;

/** Optional adapter, loaded only when ServerUtilities is installed. Empty/default teams are never shared. */
public final class ServerUtilitiesTeams implements WebPlatform.TeamProvider {

    @cpw.mods.fml.common.eventhandler.SubscribeEvent
    public void data(serverutils.events.team.ForgeTeamDataEvent event) {
        event.register(new Identity());
    }

    public static final class Identity implements NBTDataStorage.Data {

        private String uuid = UUID.randomUUID()
            .toString();

        @Override
        public String getId() {
            return "singleport_web_team";
        }

        @Override
        public NBTTagCompound serializeNBT() {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("uuid", uuid);
            return tag;
        }

        @Override
        public void deserializeNBT(NBTTagCompound tag) {
            if (tag.hasKey("uuid", 8)) uuid = UUID.fromString(tag.getString("uuid"))
                .toString();
        }
    }

    private static String identity(ForgeTeam team) {
        Identity saved = team.getData()
            .get("singleport_web_team");
        if (saved == null) {
            saved = new Identity();
            team.getData()
                .add(saved);
            team.markDirty();
        }
        return team.universe.getUUID() + ":" + saved.uuid;
    }

    @Override
    public String team(UUID player) {
        Universe universe = Universe.getNullable();
        ForgePlayer member = universe == null ? null : universe.getPlayer(player);
        ForgeTeam team = member == null ? null : member.team;
        return team == null || team.type.isNone || team.getUID() == 0 || !team.isMember(member) ? "" : identity(team);
    }

    @Override
    public boolean member(String team, UUID player) {
        String current = team(player);
        return !current.isEmpty() && current.equals(team);
    }
}
