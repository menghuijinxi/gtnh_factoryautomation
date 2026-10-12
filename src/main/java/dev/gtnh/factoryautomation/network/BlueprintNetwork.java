package dev.gtnh.factoryautomation.network;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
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
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlan;
import dev.gtnh.factoryautomation.blueprint.BlueprintSummary;
import dev.gtnh.factoryautomation.blueprint.BlueprintTool;
import io.netty.buffer.ByteBuf;

public final class BlueprintNetwork {

    private static final Map<NetHandlerPlayServer, ConcurrentLinkedQueue<Request>> PENDING = new ConcurrentHashMap<>();
    private static final Map<NetHandlerPlayServer, Long> LAST_QUERY = new ConcurrentHashMap<>();
    private static SimpleNetworkWrapper channel;

    public static void init() {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("factoryblueprint");
        channel.registerMessage(RequestHandler.class, Request.class, 0, Side.SERVER);
        channel.registerMessage(SnapshotHandler.class, Snapshot.class, 1, Side.CLIENT);
        FMLCommonHandler.instance()
            .bus()
            .register(new BlueprintNetwork());
    }

    public static void request(int action, int slot) {
        channel.sendToServer(new Request(action, slot));
    }

    public static void send(EntityPlayerMP player, NBTTagCompound tag) {
        if (player.playerNetServerHandler != null) channel.sendTo(new Snapshot(tag), player);
    }

    public static void clear() {
        dev.gtnh.factoryautomation.blueprint.BlueprintCrafting.clear();
        PENDING.clear();
        LAST_QUERY.clear();
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        dev.gtnh.factoryautomation.blueprint.BlueprintCrafting.tick();
        for (Map.Entry<NetHandlerPlayServer, ConcurrentLinkedQueue<Request>> pending : PENDING.entrySet()) {
            NetHandlerPlayServer handler = pending.getKey();
            EntityPlayerMP player = handler.playerEntity;
            ConcurrentLinkedQueue<Request> queue = pending.getValue();
            for (int i = 0; i < 8; i++) {
                Request request = queue.poll();
                if (request == null) break;
                if (player == null || player.isDead
                    || !handler.netManager.isChannelOpen()
                    || request.slot != player.inventory.currentItem
                    || !BlueprintTool.isTool(player.getHeldItem())
                    || player.openContainer != player.inventoryContainer) continue;
                ItemStack held = player.getHeldItem();
                if (request.action >= 0 && request.action <= 8) {
                    BlueprintTool.adjust(held, request.action);
                    player.inventory.markDirty();
                    player.inventoryContainer.detectAndSendChanges();
                } else if (request.action == 9) {
                    dev.gtnh.factoryautomation.upgrade.BlockPos p = BlueprintTool.anchor(player, held);
                    player.openGui(FactoryAutomation.instance, 6, player.worldObj, p.x, p.y, p.z);
                } else if (request.action == -1) {
                    long now = player.worldObj.getTotalWorldTime();
                    Long last = LAST_QUERY.get(handler);
                    if (last != null && now - last >= 0 && now - last < 10) continue;
                    LAST_QUERY.put(handler, now);
                    BlueprintData data = null;
                    dev.gtnh.factoryautomation.upgrade.BlockPos origin = null;
                    int rotation = BlueprintTool.rotation(held);
                    try {
                        data = BlueprintTool.read(held);
                        if (data == null) continue;
                        rotation = BlueprintTool.projectionRotation(player, held, data);
                        origin = BlueprintTool.anchor(player, held, data, rotation);
                        BlueprintPlan plan = new BlueprintPlan(player, data, origin, rotation);
                        plan.query(player);
                        send(player, BlueprintSummary.create(plan, -1, ""));
                    } catch (RuntimeException failure) {
                        NBTTagCompound error = BlueprintSummary.error(-1, failure);
                        if (data != null) error.setString("blueprint", data.id);
                        if (origin != null) error.setIntArray("origin", new int[] { origin.x, origin.y, origin.z });
                        error.setInteger("rotation", rotation);
                        send(player, error);
                    }
                }
            }
            if (!handler.netManager.isChannelOpen()) {
                PENDING.remove(handler);
                LAST_QUERY.remove(handler);
            }
        }
    }

    public static final class Request implements IMessage {

        public int action;
        public int slot;

        public Request() {}

        Request(int action, int slot) {
            this.action = action;
            this.slot = slot;
        }

        @Override
        public void fromBytes(ByteBuf buffer) {
            action = buffer.readByte();
            slot = buffer.readUnsignedByte();
            if (action < -1 || action > 9 || slot >= 9) throw new IllegalArgumentException("Invalid blueprint input");
        }

        @Override
        public void toBytes(ByteBuf buffer) {
            buffer.writeByte(action);
            buffer.writeByte(slot);
        }
    }

    public static final class Snapshot implements IMessage {

        public NBTTagCompound tag = new NBTTagCompound();

        public Snapshot() {}

        Snapshot(NBTTagCompound tag) {
            this.tag = tag;
        }

        @Override
        public void fromBytes(ByteBuf buffer) {
            int length = buffer.readInt();
            if (length < 0 || length > BlueprintData.MAX_BYTES || length > buffer.readableBytes())
                throw new IllegalArgumentException("Invalid blueprint response length");
            byte[] bytes = new byte[length];
            buffer.readBytes(bytes);
            try {
                tag = CompressedStreamTools.func_152457_a(bytes, new NBTSizeTracker(BlueprintData.MAX_EXPANDED_BYTES));
            } catch (IOException exception) {
                throw new IllegalArgumentException("Invalid blueprint response", exception);
            }
        }

        @Override
        public void toBytes(ByteBuf buffer) {
            try {
                byte[] bytes = CompressedStreamTools.compress(tag);
                if (bytes.length > BlueprintData.MAX_BYTES)
                    throw new IllegalArgumentException("Blueprint response too large");
                buffer.writeInt(bytes.length);
                buffer.writeBytes(bytes);
            } catch (IOException exception) {
                throw new IllegalArgumentException("Invalid blueprint response", exception);
            }
        }
    }

    public static final class RequestHandler implements IMessageHandler<Request, IMessage> {

        @Override
        public IMessage onMessage(Request message, MessageContext context) {
            ConcurrentLinkedQueue<Request> queue = PENDING
                .computeIfAbsent(context.getServerHandler(), ignored -> new ConcurrentLinkedQueue<>());
            synchronized (queue) {
                if (queue.size() < 8) queue.add(message);
            }
            return null;
        }
    }

    public static final class SnapshotHandler implements IMessageHandler<Snapshot, IMessage> {

        @Override
        public IMessage onMessage(Snapshot message, MessageContext context) {
            FactoryAutomation.proxy.receiveBlueprint(message.tag);
            return null;
        }
    }
}
