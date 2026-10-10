package dev.gtnh.factoryautomation.network;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.tileentity.TileEntity;

import appeng.container.AEBaseContainer;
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
import dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime;
import dev.gtnh.factoryautomation.gui.ContainerWireless;
import dev.gtnh.factoryautomation.gui.WirelessAEGui;

public final class WirelessNetwork {

    private static final Map<NetHandlerPlayServer, WirelessRequest> pending = new ConcurrentHashMap<>();
    private static final Map<EntityPlayerMP, SelectorOpen> pendingOpen = new ConcurrentHashMap<>();
    private static SimpleNetworkWrapper channel;
    private int ticks;

    public static void init() {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("factorywireless");
        channel.registerMessage(RequestHandler.class, WirelessRequest.class, 0, Side.SERVER);
        channel.registerMessage(SnapshotHandler.class, WirelessSnapshot.class, 1, Side.CLIENT);
        FMLCommonHandler.instance()
            .bus()
            .register(new WirelessNetwork());
    }

    public static void request(WirelessRequest request) {
        channel.sendToServer(request);
    }

    public static void clear() {
        pending.clear();
        pendingOpen.clear();
    }

    public static void openSelector(EntityPlayerMP player, TileEntity tile) {
        if (ContainerWireless.mayConfigure(player, tile)) {
            pendingOpen.put(player, new SelectorOpen(tile, player.openContainer));
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++ticks % 5 != 0) return;
        for (Map.Entry<EntityPlayerMP, SelectorOpen> entry : pendingOpen.entrySet()) {
            if (!pendingOpen.remove(entry.getKey(), entry.getValue())) continue;
            EntityPlayerMP player = entry.getKey();
            SelectorOpen open = entry.getValue();
            if (player.isDead || !player.playerNetServerHandler.netManager.isChannelOpen()
                || player.openContainer != open.container
                || !ContainerWireless.mayConfigure(player, open.tile)) continue;
            player.openGui(
                FactoryAutomation.instance,
                3,
                player.worldObj,
                open.tile.xCoord,
                open.tile.yCoord,
                open.tile.zCoord);
        }
        for (Map.Entry<NetHandlerPlayServer, WirelessRequest> entry : pending.entrySet()) {
            if (!pending.remove(entry.getKey(), entry.getValue())) continue;
            EntityPlayerMP player = entry.getKey().playerEntity;
            if (player == null || player.isDead || !entry.getKey().netManager.isChannelOpen()) continue;
            WirelessRequest request = entry.getValue();
            if (request.action == WirelessRequest.OPEN_SELECTOR && request.window == player.openContainer.windowId
                && player.openContainer instanceof AEBaseContainer container
                && container.canInteractWith(player)) {
                TileEntity tile = WirelessAEGui.tile(container);
                if (WirelessRuntime.binding(tile) != null) openSelector(player, tile);
                continue;
            }
            if (!(player.openContainer instanceof ContainerWireless)) continue;
            WirelessSnapshot result = ((ContainerWireless) player.openContainer).handle(entry.getValue());
            if (result != null) channel.sendTo(result, player);
        }
    }

    public static final class RequestHandler implements IMessageHandler<WirelessRequest, IMessage> {

        @Override
        public IMessage onMessage(WirelessRequest message, MessageContext context) {
            // World access and permissions are checked on the server tick, never on the Netty thread.
            pending.compute(
                context.getServerHandler(),
                (handler, previous) -> WirelessRequest.coalesce(previous, message));
            return null;
        }
    }

    public static final class SnapshotHandler implements IMessageHandler<WirelessSnapshot, IMessage> {

        @Override
        public IMessage onMessage(WirelessSnapshot message, MessageContext context) {
            FactoryAutomation.proxy.receiveWireless(message);
            return null;
        }
    }

    private static final class SelectorOpen {

        private final TileEntity tile;
        private final Container container;

        private SelectorOpen(TileEntity tile, Container container) {
            this.tile = tile;
            this.container = container;
        }
    }
}
