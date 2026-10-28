package dev.gtnh.factoryautomation.monitor;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.item.HeldToolSession;

public final class MonitorContainer extends Container {

    private final EntityPlayerMP owner;
    private final HeldToolSession session;
    private final TileMonitor terminal;
    private final String token = UUID.randomUUID()
        .toString();
    private String scope = "", search = "", filter = "all", selected = "";
    private int tab, page, window, resource = -1, dimension = Integer.MIN_VALUE;
    private boolean fluid, personal;
    private long sent = -100, request, epoch = -1;

    public MonitorContainer(EntityPlayerMP owner) {
        this(owner, null);
    }

    public MonitorContainer(EntityPlayerMP owner, TileMonitor terminal) {
        this.owner = owner;
        this.terminal = terminal;
        session = owner == null || terminal != null ? null
            : new HeldToolSession(owner.getHeldItem(), owner.inventory.currentItem);
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        // The client has a display-only container; the server binds either a held stack or a physical terminal.
        if (owner == null) return true;
        if (player != owner) return false;
        if (terminal != null) return terminal.canUse(player);
        return player.getHeldItem() != null && player.getHeldItem()
            .getItem() == FactoryAutomation.machineMonitor
            && session.matches(player.getHeldItem(), player.inventory.currentItem);
    }

    public void query(EntityPlayerMP player, NBTTagCompound query) {
        if (player != owner || player.openContainer != this
            || !canInteractWith(player)
            || query.getInteger("windowId") != windowId
            || !token.equals(query.getString("token"))
            || query.getLong("request") <= request) return;
        if (query.getString("search")
            .length() > 128) return;
        request = query.getLong("request");
        tab = query.getBoolean("production") ? 1 : 0;
        page = Math.max(0, Math.min(100000, query.getInteger("page")));
        search = query.getString("search");
        selected = query.getString("selected");
        if (selected.length() > 36) selected = "";
        resource = query.getInteger("resource");
        fluid = query.getBoolean("fluid");
        personal = query.getBoolean("personal");
        dimension = query.getInteger("dimension");
        int requestedWindow = query.getInteger("range");
        window = 0;
        for (int valid : MonitorQuery.WINDOWS) if (valid == requestedWindow) window = valid;
        filter = query.getString("filter");
        if (!java.util.Arrays.asList("all", "running", "idle", "disabled", "shutdown", "dormant", "unknown")
            .contains(filter)) filter = "all";
        sent = -100;
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (owner == null || !canInteractWith(owner)) return;
        String current = MonitorRuntime.access(owner.getUniqueID());
        long version = MonitorTeams.revision;
        if (sent >= 0 && MonitorRuntime.tick() - sent < 20
            && version == epoch
            && java.util.Objects.equals(current, scope)) return;
        NBTTagCompound result = new NBTTagCompound();
        MonitorData data = MonitorRuntime.data();
        if (data == null) result.setString("error", "监控存档尚未就绪，请查看服务端日志");
        else if (current == null) result.setString("error", "团队数据正在加载");
        else {
            if (!current.equals(scope) || version != epoch) {
                page = 0;
                selected = "";
                resource = -1;
            }
            String effective = personal ? MonitorTeams.personal(owner.getUniqueID(), data) : current;
            try {
                result = tab == 0 ? MonitorQuery.machines(data, effective, search, filter, page, selected, dimension)
                    : MonitorQuery.production(data, effective, search, fluid, window, page, resource);
            } catch (RuntimeException | LinkageError failure) {
                MonitorRuntime.failure("query", failure);
                result.setString("error", "信息暂时不可用");
            }
            page = result.getInteger("page");
            result.setString("scope", personal ? "个人历史" : current.startsWith("t:") ? "当前团队" : "本人");
        }
        // Re-read after query/native details, just before publishing.
        if (!canInteractWith(owner)) return;
        if (!java.util.Objects.equals(current, MonitorRuntime.access(owner.getUniqueID()))
            || version != MonitorTeams.revision) {
            result = new NBTTagCompound();
            result.setString("error", "访问范围已变化，正在刷新");
            current = null;
        }
        scope = current;
        epoch = MonitorTeams.revision;
        result.setInteger("windowId", windowId);
        result.setString("token", token);
        result.setLong("request", request);
        result.setLong("epoch", epoch);
        result.setInteger("tab", tab);
        result.setInteger("failures", MonitorRuntime.failures());
        result.setLong("unassigned", data == null ? 0 : data.ledger.unassignedEvents);
        MonitorNetwork.send(result, owner);
        sent = MonitorRuntime.tick();
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int slot) {
        return null;
    }
}
