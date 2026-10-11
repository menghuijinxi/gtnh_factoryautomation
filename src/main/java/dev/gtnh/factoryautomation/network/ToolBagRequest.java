package dev.gtnh.factoryautomation.network;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import io.netty.buffer.ByteBuf;

public final class ToolBagRequest implements IMessage {

    public static final int QUERY = 0;
    public static final int SELECT = 1;
    public static final int INVENTORY = 2;
    public int action;
    public int request;
    public int playerSlot;
    public int selection;
    public String ticket = "";

    public ToolBagRequest() {}

    public ToolBagRequest(int action, int request, int playerSlot, int selection, String ticket) {
        this.action = action;
        this.request = request;
        this.playerSlot = playerSlot;
        this.selection = selection;
        this.ticket = ticket;
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        action = buffer.readUnsignedByte();
        request = buffer.readInt();
        playerSlot = buffer.readUnsignedByte();
        selection = buffer.readByte();
        ticket = ByteBufUtils.readUTF8String(buffer);
        if (ticket.length() > 40) throw new IllegalArgumentException("Invalid tool bag ticket");
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeByte(action);
        buffer.writeInt(request);
        buffer.writeByte(playerSlot);
        buffer.writeByte(selection);
        ByteBufUtils.writeUTF8String(buffer, ticket);
    }
}
