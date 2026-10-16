package dev.gtnh.factoryautomation.network;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

import net.minecraft.network.NetHandlerPlayServer;

import cpw.mods.fml.common.FMLCommonHandler;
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
import dev.gtnh.webaccount.PresentationData;
import io.netty.buffer.ByteBuf;

/** Generic transport bridge. Server state lives in the existing server-only update mod. */
public final class WebPresentationNetwork {

    private static SimpleNetworkWrapper channel;
    private static final Map<NetHandlerPlayServer, ArrayBlockingQueue<Packet>> pending = new ConcurrentHashMap<>();
    private static final Map<NetHandlerPlayServer, UUID> connected = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<Reply> replies = new ConcurrentLinkedQueue<>();
    private static volatile int generation;

    public static void init() {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("factorywebimages");
        channel.registerMessage(RequestHandler.class, Packet.class, 0, Side.SERVER);
        channel.registerMessage(ResponseHandler.class, Packet.class, 1, Side.CLIENT);
        FMLCommonHandler.instance()
            .bus()
            .register(new WebPresentationNetwork());
    }

    public static void request(int sequence, String payload, byte[] data) {
        channel.sendToServer(new Packet(sequence, payload, data));
    }

    public static void clear() {
        ++generation;
        pending.clear();
        connected.clear();
        replies.clear();
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (Map.Entry<NetHandlerPlayServer, UUID> entry : connected.entrySet()) {
            if (entry.getKey().netManager.isChannelOpen()) continue;
            connected.remove(entry.getKey());
            try {
                Class.forName("dev.gtnh.portprobe.api.web.WebPresentation")
                    .getMethod("disconnect", UUID.class, Object.class)
                    .invoke(null, entry.getValue(), entry.getKey());
            } catch (ReflectiveOperationException ignored) {}
        }
        for (Map.Entry<NetHandlerPlayServer, ArrayBlockingQueue<Packet>> entry : pending.entrySet()) {
            NetHandlerPlayServer handler = entry.getKey();
            if (handler.playerEntity == null || !handler.netManager.isChannelOpen()) {
                pending.remove(handler);
                continue;
            }
            for (int n = 0; n < 4; n++) {
                Packet packet = entry.getValue()
                    .poll();
                if (packet == null) break;
                UUID player = handler.playerEntity.getUniqueID();
                connected.put(handler, player);
                int epoch = generation;
                Consumer<String> callback = result -> {
                    if (generation == epoch)
                        replies.add(new Reply(handler, new Packet(packet.sequence, result, new byte[0])));
                };
                try {
                    Class.forName("dev.gtnh.portprobe.api.web.WebPresentation")
                        .getMethod("gameRequest", UUID.class, Object.class, String.class, byte[].class, Consumer.class)
                        .invoke(null, player, handler, packet.payload, packet.data, callback);
                } catch (ReflectiveOperationException unavailable) {
                    callback.accept("{\"error\":\"presentation_unavailable\"}");
                }
            }
        }
        for (Reply reply; (reply = replies.poll()) != null;)
            if (reply.handler.playerEntity != null && reply.handler.netManager.isChannelOpen())
                channel.sendTo(reply.packet, reply.handler.playerEntity);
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
        public byte[] data = new byte[0];

        public Packet() {}

        public Packet(int sequence, String payload, byte[] data) {
            this.sequence = sequence;
            this.payload = payload;
            this.data = data;
        }

        @Override
        public void fromBytes(ByteBuf bytes) {
            if (bytes.readableBytes() > 24592 || bytes.readableBytes() < 8)
                throw new IllegalArgumentException("Presentation packet too large");
            sequence = bytes.readInt();
            payload = ByteBufUtils.readUTF8String(bytes);
            if (payload.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 8192)
                throw new IllegalArgumentException("Presentation metadata too large");
            int length = bytes.readInt();
            if (length < 0 || length > PresentationData.CHUNK || bytes.readableBytes() != length)
                throw new IllegalArgumentException("Invalid presentation chunk");
            data = new byte[length];
            bytes.readBytes(data);
        }

        @Override
        public void toBytes(ByteBuf bytes) {
            if (payload.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 8192
                || data.length > PresentationData.CHUNK)
                throw new IllegalArgumentException("Presentation packet too large");
            bytes.writeInt(sequence);
            ByteBufUtils.writeUTF8String(bytes, payload);
            bytes.writeInt(data.length);
            bytes.writeBytes(data);
        }
    }

    public static final class RequestHandler implements IMessageHandler<Packet, IMessage> {

        @Override
        public IMessage onMessage(Packet message, MessageContext context) {
            ArrayBlockingQueue<Packet> queue = pending
                .computeIfAbsent(context.getServerHandler(), handler -> new ArrayBlockingQueue<>(8));
            return queue.offer(message) ? null
                : new Packet(message.sequence, "{\"error\":\"presentation_busy\",\"retryAfterMs\":50}", new byte[0]);
        }
    }

    public static final class ResponseHandler implements IMessageHandler<Packet, IMessage> {

        @Override
        public IMessage onMessage(Packet message, MessageContext context) {
            FactoryAutomation.proxy.receiveWebPresentation(message);
            return null;
        }
    }
}
