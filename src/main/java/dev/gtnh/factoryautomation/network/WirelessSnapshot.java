package dev.gtnh.factoryautomation.network;

import java.util.ArrayList;
import java.util.List;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import io.netty.buffer.ByteBuf;

public final class WirelessSnapshot implements IMessage {

    public static final int PAGE_SIZE = 6;
    public int window;
    public int page;
    public int total;
    public int number;
    public boolean accessPoint;
    public String name = "";
    public String status = "unbound";
    public String error = "";
    public String network = "";
    public String search = "";
    public final List<Row> rows = new ArrayList<>();

    @Override
    public void fromBytes(ByteBuf buffer) {
        window = buffer.readInt();
        page = buffer.readInt();
        total = buffer.readInt();
        number = buffer.readInt();
        accessPoint = buffer.readBoolean();
        name = ByteBufUtils.readUTF8String(buffer);
        status = ByteBufUtils.readUTF8String(buffer);
        error = ByteBufUtils.readUTF8String(buffer);
        network = ByteBufUtils.readUTF8String(buffer);
        search = ByteBufUtils.readUTF8String(buffer);
        rows.clear();
        int count = buffer.readUnsignedByte();
        if (count > PAGE_SIZE) throw new IllegalArgumentException("Wireless snapshot exceeds page size");
        for (int i = 0; i < count; i++) {
            rows.add(
                new Row(
                    buffer.readInt(),
                    ByteBufUtils.readUTF8String(buffer),
                    ByteBufUtils.readUTF8String(buffer),
                    ByteBufUtils.readUTF8String(buffer)));
        }
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeInt(window);
        buffer.writeInt(page);
        buffer.writeInt(total);
        buffer.writeInt(number);
        buffer.writeBoolean(accessPoint);
        ByteBufUtils.writeUTF8String(buffer, name);
        ByteBufUtils.writeUTF8String(buffer, status);
        ByteBufUtils.writeUTF8String(buffer, error);
        ByteBufUtils.writeUTF8String(buffer, network);
        ByteBufUtils.writeUTF8String(buffer, search);
        buffer.writeByte(rows.size());
        for (Row row : rows) {
            buffer.writeInt(row.number);
            ByteBufUtils.writeUTF8String(buffer, row.name);
            ByteBufUtils.writeUTF8String(buffer, row.network);
            ByteBufUtils.writeUTF8String(buffer, row.status);
        }
    }

    public static final class Row {

        public final int number;
        public final String name;
        public final String network;
        public final String status;

        public Row(int number, String name, String network, String status) {
            this.number = number;
            this.name = name;
            this.network = network;
            this.status = status;
        }
    }
}
