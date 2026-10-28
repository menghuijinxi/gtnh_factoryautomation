package dev.gtnh.factoryautomation.monitor;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import serverutils.events.team.ForgeTeamDataEvent;
import serverutils.events.team.ForgeTeamDeletedEvent;
import serverutils.events.team.ForgeTeamPlayerJoinedEvent;
import serverutils.events.team.ForgeTeamPlayerLeftEvent;
import serverutils.lib.data.ForgePlayer;
import serverutils.lib.data.ForgeTeam;
import serverutils.lib.data.NBTDataStorage;
import serverutils.lib.data.Universe;

/** Independent of HTTP. Adopts an existing web identity once, then keeps its persisted asset scope stable. */
public final class MonitorServerUtilities implements MonitorTeams.Provider {

    public static final class Identity implements NBTDataStorage.Data {

        private String uuid = UUID.randomUUID()
            .toString();
        private boolean established;

        @Override
        public String getId() {
            return "factoryautomation_monitor_team";
        }

        @Override
        public NBTTagCompound serializeNBT() {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("uuid", uuid);
            tag.setBoolean("established", established);
            return tag;
        }

        @Override
        public void deserializeNBT(NBTTagCompound tag) {
            if (!tag.hasKey("uuid", 8)) return;
            uuid = UUID.fromString(tag.getString("uuid"))
                .toString();
            established = !tag.hasKey("established") || tag.getBoolean("established");
        }
    }

    @SubscribeEvent
    public void data(ForgeTeamDataEvent event) {
        event.register(new Identity());
    }

    @Override
    public String team(UUID player) {
        Universe universe = Universe.getNullable();
        if (universe == null || !Universe.loaded()) return null;
        ForgePlayer member = universe.getPlayer(player);
        if (member == null) return null;
        ForgeTeam team = member.team;
        if (team == null || team.type.isNone || team.getUID() == 0 || !team.isMember(member)) return "";
        Identity saved = (Identity) team.getData()
            .getRaw("factoryautomation_monitor_team");
        if (saved == null) {
            saved = new Identity();
            team.getData()
                .add(saved);
            team.markDirty();
        }
        if (!saved.established) {
            NBTDataStorage.Data existing = team.getData()
                .getRaw("singleport_web_team");
            if (existing != null) {
                String webId = existing.serializeNBT()
                    .getString("uuid");
                try {
                    saved.uuid = UUID.fromString(webId)
                        .toString();
                } catch (IllegalArgumentException invalid) {
                    MonitorRuntime.failure("teamIdentity", invalid);
                }
            }
            saved.established = true;
            team.markDirty();
        }
        return universe.getUUID() + ":" + saved.uuid;
    }

    @SubscribeEvent
    public void joined(ForgeTeamPlayerJoinedEvent event) {
        invalidate();
        MonitorRuntime.membershipChanged(
            event.getPlayer()
                .getId());
    }

    @SubscribeEvent
    public void left(ForgeTeamPlayerLeftEvent event) {
        invalidate();
        MonitorRuntime.membershipChanged(
            event.getPlayer()
                .getId());
    }

    @SubscribeEvent
    public void deleted(ForgeTeamDeletedEvent event) {
        invalidate();
    }

    private static void invalidate() {
        MonitorTeams.revision++;
    }
}
