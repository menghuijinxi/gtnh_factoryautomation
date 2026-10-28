package dev.gtnh.factoryautomation.monitor;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

public final class MonitorNetwork {

    private static SimpleNetworkWrapper channel;
    private static final Map<UUID, NBTTagCompound> pending = new ConcurrentHashMap<>();
    public static final AtomicReference<NBTTagCompound> received = new AtomicReference<>();

    public static void init() {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("factorymonitor");
        channel.registerMessage(QueryHandler.class, Query.class, 0, Side.SERVER);
        channel.registerMessage(ReplyHandler.class, Packet.class, 1, Side.CLIENT);
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(new MonitorNetwork());
    }

    public static void clear() {
        pending.clear();
        received.set(null);
    }

    public static void send(NBTTagCompound tag, EntityPlayerMP player) {
        channel.sendTo(new Packet(tag), player);
    }

    public static void query(NBTTagCompound tag) {
        channel.sendToServer(new Query(tag));
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        int count = 0;
        for (Map.Entry<UUID, NBTTagCompound> entry : pending.entrySet()) {
            if (++count > 32) break;
            if (!pending.remove(entry.getKey(), entry.getValue())) continue;
            EntityPlayerMP player = null;
            for (Object online : MinecraftServer.getServer()
                .getConfigurationManager().playerEntityList)
                if (online instanceof EntityPlayerMP candidate && candidate.getUniqueID()
                    .equals(entry.getKey())) player = candidate;
            if (player != null && player.openContainer instanceof MonitorContainer container)
                container.query(player, entry.getValue());
        }
    }

    public static class Packet implements IMessage {

        public NBTTagCompound tag;

        public Packet() {}

        Packet(NBTTagCompound tag) {
            this.tag = tag;
        }

        protected int limit() {
            return 1024 * 1024;
        }

        @Override
        public void fromBytes(ByteBuf buffer) {
            int length = buffer.readInt();
            if (length <= 0 || length > limit() || length > buffer.readableBytes())
                throw new IllegalArgumentException("Invalid monitor packet size");
            byte[] bytes = new byte[length];
            buffer.readBytes(bytes);
            try {
                tag = CompressedStreamTools.func_152457_a(bytes, new NBTSizeTracker(4L * limit()));
            } catch (IOException failure) {
                throw new IllegalArgumentException("Invalid monitor packet", failure);
            }
        }

        @Override
        public void toBytes(ByteBuf buffer) {
            try {
                byte[] bytes = CompressedStreamTools.compress(tag);
                if (bytes.length > limit()) throw new IllegalArgumentException("Oversized monitor packet");
                buffer.writeInt(bytes.length);
                buffer.writeBytes(bytes);
            } catch (IOException failure) {
                throw new IllegalArgumentException("Cannot encode monitor packet", failure);
            }
        }
    }

    public static final class Query extends Packet {

        public Query() {}

        Query(NBTTagCompound tag) {
            super(tag);
        }

        @Override
        protected int limit() {
            return 4096;
        }
    }

    public static final class QueryHandler implements IMessageHandler<Query, IMessage> {

        @Override
        public IMessage onMessage(Query message, MessageContext context) {
            pending.put(context.getServerHandler().playerEntity.getUniqueID(), message.tag);
            return null;
        }
    }

    public static final class ReplyHandler implements IMessageHandler<Packet, IMessage> {

        @Override
        public IMessage onMessage(Packet message, MessageContext context) {
            received.set(message.tag);
            return null;
        }
    }
}
