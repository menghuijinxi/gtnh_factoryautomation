package dev.gtnh.factoryautomation.network;

import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import dev.gtnh.factoryautomation.upgrade.UpgradeFailure;
import dev.gtnh.factoryautomation.upgrade.UpgradePreview;
import io.netty.buffer.ByteBuf;

public final class PreviewResponse implements IMessage {

    public int id;
    public int dimension;
    public BlockPos position;
    public int flags;
    public int slot;
    public int chainRadius;
    public int penetration;
    public int required;
    public int available;
    public boolean creative;
    public ItemStack target;
    public UpgradeFailure failure;

    public PreviewResponse() {}

    public PreviewResponse(PreviewRequest request, UpgradePreview preview, boolean creative) {
        id = request.id;
        dimension = request.dimension;
        position = request.position;
        flags = request.flags;
        slot = request.slot;
        chainRadius = request.chainRadius;
        penetration = request.penetration;
        required = preview.positions.size();
        available = preview.available;
        target = ItemStack.copyItemStack(preview.target);
        failure = preview.failure;
        this.creative = creative;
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
        required = buffer.readUnsignedShort();
        available = buffer.readUnsignedShort();
        creative = buffer.readBoolean();
        failure = UpgradeFailure.byId(buffer.readUnsignedByte());
        target = ByteBufUtils.readItemStack(buffer);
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
        buffer.writeShort(required);
        buffer.writeShort(available);
        buffer.writeBoolean(creative);
        buffer.writeByte(failure.ordinal());
        ByteBufUtils.writeItemStack(buffer, target);
    }
}
