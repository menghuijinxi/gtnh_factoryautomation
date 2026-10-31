package dev.gtnh.factoryautomation.network;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;
import dev.gtnh.factoryautomation.toolbag.ToolBagSession;

public final class ToolBagNetwork {

    private static final Map<NetHandlerPlayServer, ToolBagRequest> pending = new ConcurrentHashMap<>();
    private static final Map<EntityPlayerMP, WheelTicket> tickets = new WeakHashMap<>();
    private static SimpleNetworkWrapper channel;

    public static void init() {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("factorytoolbag");
        channel.registerMessage(RequestHandler.class, ToolBagRequest.class, 0, Side.SERVER);
        channel.registerMessage(SnapshotHandler.class, ToolBagSnapshot.class, 1, Side.CLIENT);
        FMLCommonHandler.instance()
            .bus()
            .register(new ToolBagNetwork());
    }

    public static void request(ToolBagRequest request) {
        channel.sendToServer(request);
    }

    public static void sync(EntityPlayerMP player) {
        ToolBagSession session = ToolBagRuntime.session(player);
        ToolBagSnapshot snapshot = session == null ? new ToolBagSnapshot()
            : new ToolBagSnapshot(
                -1,
                "",
                session.playerSlot,
                session.bag,
                session,
                player.inventory.getStackInSlot(session.playerSlot));
        if (player.playerNetServerHandler != null && player.playerNetServerHandler.netManager.isChannelOpen())
            channel.sendTo(snapshot, player);
    }

    public static void clear() {
        pending.clear();
        tickets.clear();
    }

    public static void invalidate(EntityPlayerMP player) {
        tickets.remove(player);
        if (player.playerNetServerHandler != null) pending.remove(player.playerNetServerHandler);
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (Map.Entry<NetHandlerPlayServer, ToolBagRequest> entry : pending.entrySet()) {
            if (!pending.remove(entry.getKey(), entry.getValue())) continue;
            NetHandlerPlayServer handler = entry.getKey();
            EntityPlayerMP player = handler.playerEntity;
            ToolBagRequest request = entry.getValue();
            if (player == null || player.isDead
                || !handler.netManager.isChannelOpen()
                || request.playerSlot != player.inventory.currentItem
                || player.openContainer != player.inventoryContainer) continue;
            ToolBagRuntime.reconcile(player);
            ToolBagSession session = ToolBagRuntime.session(player);
            ItemStack held = player.getHeldItem();
            ItemStack bag = ToolBagContents.isBag(held) ? held
                : session != null && session.playerSlot == request.playerSlot && session.owns(held) ? session.bag
                    : null;
            if (bag == null) continue;
            if (request.action == ToolBagRequest.QUERY) {
                ToolBagContents.ensureIdentity(bag);
                WheelTicket ticket = new WheelTicket(request.playerSlot, bag, session);
                tickets.put(player, ticket);
                channel.sendTo(
                    new ToolBagSnapshot(
                        request.request,
                        ticket.id,
                        request.playerSlot,
                        bag,
                        session,
                        session == null ? null : held),
                    player);
            } else if (request.action == ToolBagRequest.SELECT) {
                WheelTicket ticket = tickets.remove(player);
                if (ticket != null && ticket.id.equals(request.ticket)
                    && ticket.matches(request.playerSlot, bag, session))
                    ToolBagRuntime.select(player, request.selection);
            } else if (request.action == ToolBagRequest.INVENTORY) {
                tickets.remove(player);
                ToolBagRuntime.restore(player);
                player.openGui(FactoryAutomation.instance, 4, player.worldObj, player.inventory.currentItem, 0, 0);
            }
        }
    }

    public static final class RequestHandler implements IMessageHandler<ToolBagRequest, IMessage> {

        @Override
        public IMessage onMessage(ToolBagRequest request, MessageContext context) {
            // Only the latest input per connection is retained; execution and ownership checks run on the game thread.
            pending.put(context.getServerHandler(), request);
            return null;
        }
    }

    public static final class SnapshotHandler implements IMessageHandler<ToolBagSnapshot, IMessage> {

        @Override
        public IMessage onMessage(ToolBagSnapshot snapshot, MessageContext context) {
            FactoryAutomation.proxy.receiveToolBag(snapshot);
            return null;
        }
    }

    static final class WheelTicket {

        final String id = UUID.randomUUID()
            .toString();
        private final String bagId;
        private final int revision;
        private final int playerSlot;
        private final String sessionToken;

        WheelTicket(int playerSlot, ItemStack bag, ToolBagSession session) {
            this.playerSlot = playerSlot;
            bagId = ToolBagContents.identity(bag);
            revision = ToolBagContents.revision(bag);
            sessionToken = session == null ? "" : session.token;
        }

        boolean matches(int slot, ItemStack bag, ToolBagSession session) {
            return slot == playerSlot && bagId.equals(ToolBagContents.identity(bag))
                && revision == ToolBagContents.revision(bag)
                && sessionToken.equals(session == null ? "" : session.token);
        }
    }
}
