package dev.gtnh.factoryautomation.network;

import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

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

    static final int PREVIEW_CHUNK_BYTES = 24 * 1024;
    static final long PREVIEW_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(30);
    // Leave room for the discriminator, action, slot and length below C17's exclusive 32767-byte limit.
    private static final int MAX_SINGLE_PREVIEW_BYTES = 32759;
    private static final Map<NetHandlerPlayServer, PendingRequests> PENDING = new ConcurrentHashMap<>();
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
        sendPreview(data.encode(), slot, channel::sendToServer);
    }

    static void sendPreview(byte[] preview, int slot, Consumer<Request> send) {
        if (preview.length == 0 || preview.length > BlueprintData.MAX_BYTES || slot < 0 || slot >= 9)
            throw new IllegalArgumentException("Invalid blueprint import");
        if (preview.length <= PREVIEW_CHUNK_BYTES) {
            Request request = new Request(11, slot);
            request.preview = preview;
            send.accept(request);
            return;
        }
        UUID transfer = UUID.randomUUID();
        for (int offset = 0; offset < preview.length; offset += PREVIEW_CHUNK_BYTES) {
            Request request = new Request(15, slot);
            request.transfer = transfer;
            request.total = preview.length;
            request.offset = offset;
            request.preview = Arrays
                .copyOfRange(preview, offset, Math.min(offset + PREVIEW_CHUNK_BYTES, preview.length));
            send.accept(request);
        }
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
        for (Map.Entry<NetHandlerPlayServer, PendingRequests> pending : PENDING.entrySet()) {
            NetHandlerPlayServer handler = pending.getKey();
            EntityPlayerMP player = handler.playerEntity;
            PendingRequests queue = pending.getValue();
            queue.expire(System.nanoTime());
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
        public UUID transfer;
        public int total;
        public int offset;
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
            if (action < -1 || action > 15 || slot >= 9) throw new IllegalArgumentException("Invalid blueprint input");
            if (action == 10) {
                window = buffer.readUnsignedByte();
                group = buffer.readInt();
                category = buffer.readByte();
                checked = buffer.readBoolean();
                if (group < BlueprintSelection.INVERT_CATEGORY
                    || group >= dev.gtnh.factoryautomation.blueprint.BlueprintGeometry.MAX_CELLS
                    || category < -1
                    || category > 3) throw new IllegalArgumentException("Invalid blueprint selection");
            } else if (action == 11 || action == 15) {
                if (action == 15) {
                    transfer = new UUID(buffer.readLong(), buffer.readLong());
                    total = buffer.readInt();
                    offset = buffer.readInt();
                }
                int length = buffer.readInt();
                if (length <= 0 || length > (action == 15 ? PREVIEW_CHUNK_BYTES : MAX_SINGLE_PREVIEW_BYTES)
                    || length != buffer.readableBytes()) throw new IllegalArgumentException("Invalid blueprint import");
                preview = new byte[length];
                buffer.readBytes(preview);
                if (action == 15) validateFragment();
            }
        }

        @Override
        public void toBytes(ByteBuf buffer) {
            if (action == 15) validateFragment();
            else if (action == 11 && (preview.length == 0 || preview.length > MAX_SINGLE_PREVIEW_BYTES))
                throw new IllegalArgumentException("Invalid blueprint import");
            buffer.writeByte(action);
            buffer.writeByte(slot);
            if (action == 10) {
                buffer.writeByte(window);
                buffer.writeInt(group);
                buffer.writeByte(category);
                buffer.writeBoolean(checked);
            } else if (action == 11 || action == 15) {
                if (action == 15) {
                    buffer.writeLong(transfer.getMostSignificantBits());
                    buffer.writeLong(transfer.getLeastSignificantBits());
                    buffer.writeInt(total);
                    buffer.writeInt(offset);
                }
                buffer.writeInt(preview.length);
                buffer.writeBytes(preview);
            }
        }

        private void validateFragment() {
            if (transfer == null || total <= 0
                || total > BlueprintData.MAX_BYTES
                || slot < 0
                || slot >= 9
                || offset < 0
                || offset >= total
                || preview.length != Math.min(PREVIEW_CHUNK_BYTES, total - offset))
                throw new IllegalArgumentException("Invalid blueprint import fragment");
        }
    }

    /** Reassemble before enqueueing so the eight-request limit cannot discard a large import's later fragments. */
    static final class PendingRequests {

        private final ConcurrentLinkedQueue<Request> requests = new ConcurrentLinkedQueue<>();
        private PreviewTransfer preview;

        synchronized void offer(Request request, long now) {
            expire(now);
            if (request.action == 15) {
                try {
                    if (request.offset == 0) preview = new PreviewTransfer(request, now);
                    if (preview == null) return;
                    request = preview.append(request);
                    if (request == null) return;
                    preview = null;
                } catch (IllegalArgumentException failure) {
                    preview = null;
                    FactoryAutomation.LOG.warn("NEI blueprint transfer rejected", failure);
                    return;
                }
            } else if (request.action == 11) preview = null;
            if (requests.size() < 8) requests.add(request);
        }

        Request poll() {
            return requests.poll();
        }

        synchronized void expire(long now) {
            if (preview != null && now - preview.started >= PREVIEW_TIMEOUT_NANOS) preview = null;
        }
    }

    private static final class PreviewTransfer {

        private final UUID id;
        private final int slot;
        private final byte[] bytes;
        private final long started;
        private int received;

        PreviewTransfer(Request first, long now) {
            first.validateFragment();
            id = first.transfer;
            slot = first.slot;
            bytes = new byte[first.total];
            started = now;
        }

        Request append(Request fragment) {
            fragment.validateFragment();
            if (!id.equals(fragment.transfer) || slot != fragment.slot
                || bytes.length != fragment.total
                || received != fragment.offset)
                throw new IllegalArgumentException("Mismatched blueprint import fragment");
            System.arraycopy(fragment.preview, 0, bytes, received, fragment.preview.length);
            received += fragment.preview.length;
            if (received != bytes.length) return null;
            Request request = new Request(11, slot);
            request.preview = bytes;
            return request;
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
            PENDING.computeIfAbsent(context.getServerHandler(), ignored -> new PendingRequests())
                .offer(message, System.nanoTime());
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
