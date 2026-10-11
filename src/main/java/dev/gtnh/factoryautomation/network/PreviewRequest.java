package dev.gtnh.factoryautomation.network;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import io.netty.buffer.ByteBuf;

/** Coordinates identify an advisory query; the server validates reach, aim, tool and settings itself. */
public final class PreviewRequest implements IMessage {

    public int id;
    public int dimension;
    public BlockPos position;
    public int flags;
    public int slot;
    public int chainRadius;
    public int penetration;

    public PreviewRequest() {}

    public PreviewRequest(int id, int dimension, BlockPos position, int flags, int slot) {
        this(id, dimension, position, flags, slot, 1);
    }

    public PreviewRequest(int id, int dimension, BlockPos position, int flags, int slot, int chainRadius) {
        this(id, dimension, position, flags, slot, chainRadius, 0);
    }

    public PreviewRequest(int id, int dimension, BlockPos position, int flags, int slot, int chainRadius,
        int penetration) {
        this.id = id;
        this.dimension = dimension;
        this.position = position;
        this.flags = flags;
        this.slot = slot;
        this.chainRadius = chainRadius;
        this.penetration = penetration;
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        id = buffer.readInt();
        dimension = buffer.readInt();
        position = new BlockPos(buffer.readInt(), buffer.readInt(), buffer.readInt());
        flags = buffer.readUnsignedByte();
        slot = buffer.readUnsignedByte();
        chainRadius = buffer.readUnsignedByte();
        penetration = buffer.readUnsignedByte();
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeInt(id);
        buffer.writeInt(dimension);
        buffer.writeInt(position.x);
        buffer.writeInt(position.y);
        buffer.writeInt(position.z);
        buffer.writeByte(flags);
        buffer.writeByte(slot);
        buffer.writeByte(chainRadius);
        buffer.writeByte(penetration);
    }
}
