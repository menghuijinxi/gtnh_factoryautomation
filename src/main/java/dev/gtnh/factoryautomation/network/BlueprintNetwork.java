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
import dev.gtnh.factoryautomation.blueprint.BlueprintImport;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlan;
import dev.gtnh.factoryautomation.blueprint.BlueprintSelection;
import dev.gtnh.factoryautomation.blueprint.BlueprintSummary;
import dev.gtnh.factoryautomation.blueprint.BlueprintTool;
import dev.gtnh.factoryautomation.gui.ContainerBlueprint;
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

    public static void select(int window, int group, int category, boolean checked) {
        Request request = new Request(10, 0);
        request.window = window;
        request.group = group;
        request.category = category;
        request.checked = checked;
        channel.sendToServer(request);
    }

    public static void importPreview(BlueprintData data, int slot) {
        Request request = new Request(11, slot);
        request.preview = data.encode();
        channel.sendToServer(request);
    }

    public static void send(EntityPlayerMP player, NBTTagCompound tag) {
        if (player.playerNetServerHandler != null) channel.sendTo(new Snapshot(tag), player);
    }

    public static void clear() {
        PENDING.clear();
        LAST_QUERY.clear();
        dev.gtnh.factoryautomation.blueprint.BlueprintUndo.clear();
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        dev.gtnh.factoryautomation.blueprint.BlueprintUndo.tick();
        for (Map.Entry<NetHandlerPlayServer, ConcurrentLinkedQueue<Request>> pending : PENDING.entrySet()) {
            NetHandlerPlayServer handler = pending.getKey();
            EntityPlayerMP player = handler.playerEntity;
            ConcurrentLinkedQueue<Request> queue = pending.getValue();
            for (int i = 0; i < 8; i++) {
                Request request = queue.poll();
                if (request == null) break;
                if (player != null && !player.isDead && handler.netManager.isChannelOpen() && request.action == 10) {
                    if (player.openContainer instanceof ContainerBlueprint container
                        && container.windowId == request.window)
                        container.select(player, request.group, request.category, request.checked);
                    continue;
                }
                if (player == null || player.isDead
                    || !handler.netManager.isChannelOpen()
                    || request.slot != player.inventory.currentItem
                    || !BlueprintTool.isTool(player.getHeldItem())
                    || player.openContainer != player.inventoryContainer) continue;
                ItemStack held = player.getHeldItem();
                if (BlueprintTool.initializeTranslation(player, held)) {
                    player.inventory.markDirty();
                    player.inventoryContainer.detectAndSendChanges();
                }
                if (request.action == 11) {
                    try {
                        BlueprintData data = BlueprintImport.validate(BlueprintData.decode(request.preview));
                        BlueprintTool.save(held, data, player, null);
                        NBTTagCompound tag = BlueprintTool.tag(held);
                        tag.setInteger(
                            "operation",
                            dev.gtnh.factoryautomation.blueprint.BlueprintOperation.COPY.ordinal());
                        BlueprintTool.write(held, tag);
                        player.inventory.markDirty();
                        player.inventoryContainer.detectAndSendChanges();
                        player.addChatMessage(
                            new net.minecraft.util.ChatComponentTranslation(
                                "factoryautomation.blueprint.nei_saved",
                                data.cells.size()));
                    } catch (RuntimeException failure) {
                        for (net.minecraft.util.IChatComponent line : BlueprintSummary.chatMessages(failure))
                            player.addChatMessage(line);
                        FactoryAutomation.LOG
                            .warn("NEI blueprint import rejected: {}", BlueprintSummary.error(-1, failure), failure);
                    }
                } else if (request.action >= 0 && request.action <= 8 && BlueprintTool.canProject(held)) {
                    BlueprintTool.adjust(held, request.action);
                    player.inventory.markDirty();
                    player.inventoryContainer.detectAndSendChanges();
                } else if (request.action == 9 && BlueprintTool.canProject(held)) {
                    dev.gtnh.factoryautomation.blueprint.BlueprintPlacement.use(player, null);
                } else if (request.action == 12 && BlueprintTool.canProject(held)) {
                    try {
                        if (BlueprintTool.read(held) == null) continue;
                        boolean fixed = BlueprintTool.toggleFixed(player, held);
                        player.inventory.markDirty();
                        player.inventoryContainer.detectAndSendChanges();
                        player.addChatMessage(
                            new net.minecraft.util.ChatComponentTranslation(
                                "factoryautomation.blueprint." + (fixed ? "fixed" : "following")));
                    } catch (RuntimeException failure) {
                        for (net.minecraft.util.IChatComponent line : BlueprintSummary.chatMessages(failure))
                            player.addChatMessage(line);
                        FactoryAutomation.LOG.warn("Blueprint projection toggle rejected", failure);
                    }
                } else if (request.action == 14) {
                    dev.gtnh.factoryautomation.blueprint.BlueprintUndo.execute(player);
                } else if (request.action == 13) {
                    try {
                        if (BlueprintTool.beginAirSelection(player, held)) {
                            player.inventory.markDirty();
                            player.inventoryContainer.detectAndSendChanges();
                        }
                    } catch (RuntimeException failure) {
                        for (net.minecraft.util.IChatComponent line : BlueprintSummary.chatMessages(failure))
                            player.addChatMessage(line);
                        FactoryAutomation.LOG.warn("Blueprint air selection rejected", failure);
                    }
                } else if (request.action == -1 && BlueprintTool.canProject(held)) {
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
        public int window;
        public int group;
        public int category;
        public boolean checked;
        public byte[] preview = new byte[0];

        public Request() {}

        Request(int action, int slot) {
            this.action = action;
            this.slot = slot;
        }

        @Override
        public void fromBytes(ByteBuf buffer) {
            action = buffer.readByte();
            slot = buffer.readUnsignedByte();
            if (action < -1 || action > 14 || slot >= 9) throw new IllegalArgumentException("Invalid blueprint input");
            if (action == 10) {
                window = buffer.readUnsignedByte();
                group = buffer.readInt();
                category = buffer.readByte();
                checked = buffer.readBoolean();
                if (group < BlueprintSelection.INVERT_CATEGORY
                    || group >= dev.gtnh.factoryautomation.blueprint.BlueprintGeometry.MAX_CELLS
                    || category < -1
                    || category > 3) throw new IllegalArgumentException("Invalid blueprint selection");
            } else if (action == 11) {
                int length = buffer.readInt();
                if (length <= 0 || length > BlueprintData.MAX_BYTES || length > buffer.readableBytes())
                    throw new IllegalArgumentException("Invalid blueprint import");
                preview = new byte[length];
                buffer.readBytes(preview);
            }
        }

        @Override
        public void toBytes(ByteBuf buffer) {
            buffer.writeByte(action);
            buffer.writeByte(slot);
            if (action == 10) {
                buffer.writeByte(window);
                buffer.writeInt(group);
                buffer.writeByte(category);
                buffer.writeBoolean(checked);
            } else if (action == 11) {
                if (preview.length == 0 || preview.length > BlueprintData.MAX_BYTES)
                    throw new IllegalArgumentException("Invalid blueprint import");
                buffer.writeInt(preview.length);
                buffer.writeBytes(preview);
            }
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
