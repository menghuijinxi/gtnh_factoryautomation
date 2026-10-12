package dev.gtnh.factoryautomation.network;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

import net.minecraft.network.NetHandlerPlayServer;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import dev.gtnh.factoryautomation.FactoryAutomation;
import io.netty.buffer.ByteBuf;

/** Transport only. The existing server-only mod owns accounts, storage and verification. */
public final class WebAccountNetwork {

    private static SimpleNetworkWrapper channel;
    private static final Map<NetHandlerPlayServer, Packet> pending = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<Reply> replies = new ConcurrentLinkedQueue<>();
    private static volatile int generation;

    public static void init() {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("factorywebaccount");
        channel.registerMessage(RequestHandler.class, Packet.class, 0, Side.SERVER);
        channel.registerMessage(ResponseHandler.class, Packet.class, 1, Side.CLIENT);
        FMLCommonHandler.instance()
            .bus()
            .register(new WebAccountNetwork());
    }

    public static void request(int sequence, String payload) {
        channel.sendToServer(new Packet(sequence, payload));
    }

    public static void clear() {
        ++generation;
        pending.clear();
        replies.clear();
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (Map.Entry<NetHandlerPlayServer, Packet> entry : pending.entrySet()) {
            if (!pending.remove(entry.getKey(), entry.getValue())) continue;
            NetHandlerPlayServer handler = entry.getKey();
            if (handler.playerEntity == null || handler.playerEntity.isDead || !handler.netManager.isChannelOpen())
                continue;
            Packet request = entry.getValue();
            int epoch = generation;
            Consumer<String> callback = payload -> {
                if (epoch == generation) replies.add(new Reply(handler, new Packet(request.sequence, payload)));
            };
            if (!Loader.isModLoaded("singleporthttpprobe")) {
                callback.accept("{\"error\":\"web_unavailable\"}");
                continue;
            }
            try {
                // Identity is taken from the server player, never from any packet fields.
                Class.forName("dev.gtnh.portprobe.auth.WebAuth")
                    .getMethod("gameRequest", UUID.class, String.class, String.class, Consumer.class)
                    .invoke(
                        null,
                        handler.playerEntity.getUniqueID(),
                        handler.playerEntity.getCommandSenderName(),
                        request.payload,
                        callback);
            } catch (ReflectiveOperationException error) {
                callback.accept("{\"error\":\"web_unavailable\"}");
            }
        }
        for (Reply reply; (reply = replies.poll()) != null;) {
            if (reply.handler.playerEntity != null && reply.handler.netManager.isChannelOpen())
                channel.sendTo(reply.packet, reply.handler.playerEntity);
        }
    }

    private static final class Reply {

        final NetHandlerPlayServer handler;
        final Packet packet;

        Reply(NetHandlerPlayServer handler, Packet packet) {
            this.handler = handler;
            this.packet = packet;
        }
    }

    public static final class Packet implements IMessage {

        public int sequence;
        public String payload = "";

        public Packet() {}

        public Packet(int sequence, String payload) {
            this.sequence = sequence;
            this.payload = payload;
        }

        @Override
        public void fromBytes(ByteBuf bytes) {
            if (bytes.readableBytes() > 8192) throw new IllegalArgumentException("Account packet too large");
            sequence = bytes.readInt();
            payload = ByteBufUtils.readUTF8String(bytes);
            if (payload.length() > 4096 || bytes.isReadable())
                throw new IllegalArgumentException("Account packet too large");
        }

        @Override
        public void toBytes(ByteBuf bytes) {
            if (payload.length() > 4096) throw new IllegalArgumentException("Account packet too large");
            bytes.writeInt(sequence);
            ByteBufUtils.writeUTF8String(bytes, payload);
        }
    }

    public static final class RequestHandler implements IMessageHandler<Packet, IMessage> {

        @Override
        public IMessage onMessage(Packet message, MessageContext context) {
            pending.putIfAbsent(context.getServerHandler(), message);
            return null;
        }
    }

    public static final class ResponseHandler implements IMessageHandler<Packet, IMessage> {

        @Override
        public IMessage onMessage(Packet message, MessageContext context) {
            FactoryAutomation.proxy.receiveWebAccount(message);
            return null;
        }
    }
}
