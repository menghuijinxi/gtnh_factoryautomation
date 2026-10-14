package dev.gtnh.factoryautomation.network;

import java.io.IOException;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import dev.gtnh.factoryautomation.FactoryAutomation;
import io.netty.buffer.ByteBuf;

public final class StorageDiagnosticNetwork {

    public static final int MAX_BYTES = 1024 * 1024;
    public static final int MAX_EXPANDED_BYTES = 8 * 1024 * 1024;
    private static SimpleNetworkWrapper channel;

    public static void init() {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("factoryaediag");
        channel.registerMessage(Handler.class, Snapshot.class, 0, Side.CLIENT);
    }

    public static void send(NBTTagCompound tag, EntityPlayerMP player) {
        channel.sendTo(new Snapshot(tag), player);
    }

    public static final class Snapshot implements IMessage {

        public NBTTagCompound tag;

        public Snapshot() {}

        public Snapshot(NBTTagCompound tag) {
            this.tag = tag;
        }

        @Override
        public void fromBytes(ByteBuf buffer) {
            int length = buffer.readInt();
            if (length <= 0 || length > MAX_BYTES || length > buffer.readableBytes())
                throw new IllegalArgumentException("Invalid storage diagnostic snapshot length");
            byte[] bytes = new byte[length];
            buffer.readBytes(bytes);
            try {
                tag = CompressedStreamTools.func_152457_a(bytes, new NBTSizeTracker(MAX_EXPANDED_BYTES));
            } catch (IOException e) {
                throw new IllegalArgumentException("Invalid storage diagnostic snapshot", e);
            }
        }

        @Override
        public void toBytes(ByteBuf buffer) {
            try {
                byte[] bytes = CompressedStreamTools.compress(tag);
                if (bytes.length > MAX_BYTES)
                    throw new IllegalArgumentException("Storage diagnostic snapshot is too large");
                buffer.writeInt(bytes.length);
                buffer.writeBytes(bytes);
            } catch (IOException e) {
                throw new IllegalArgumentException("Cannot encode storage diagnostic snapshot", e);
            }
        }
    }

    public static final class Handler implements IMessageHandler<Snapshot, IMessage> {

        @Override
        public IMessage onMessage(Snapshot message, MessageContext context) {
            FactoryAutomation.proxy.receiveStorageDiagnostic(message.tag);
            return null;
        }
    }

    private StorageDiagnosticNetwork() {}
}
