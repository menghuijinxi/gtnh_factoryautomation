package dev.gtnh.factoryautomation.network;

import java.util.ArrayList;
import java.util.List;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import io.netty.buffer.ByteBuf;

public final class WirelessSnapshot implements IMessage {

    public static final int PAGE_SIZE = 6;
    public static final int CATALOG_PAGE_SIZE = 128;
    public boolean catalog;
    public int window;
    public int page;
    public int total;
    public int number;
    public int accessPoints;
    public int loadedPoints;
    public int usedChannels;
    public int totalChannels;
    public boolean accessPoint;
    public boolean energyReceiver;
    public boolean vacuum;
    public int vacuumColor = -1;
    public double transferRate;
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
        catalog = buffer.readBoolean();
        total = buffer.readInt();
        number = buffer.readInt();
        accessPoints = buffer.readInt();
        loadedPoints = buffer.readInt();
        usedChannels = buffer.readInt();
        totalChannels = buffer.readInt();
        accessPoint = buffer.readBoolean();
        energyReceiver = buffer.readBoolean();
        vacuum = buffer.readBoolean();
        vacuumColor = buffer.readByte();
        transferRate = buffer.readDouble();
        name = ByteBufUtils.readUTF8String(buffer);
        status = ByteBufUtils.readUTF8String(buffer);
        error = ByteBufUtils.readUTF8String(buffer);
        network = ByteBufUtils.readUTF8String(buffer);
        search = ByteBufUtils.readUTF8String(buffer);
        rows.clear();
        int count = buffer.readUnsignedByte();
        if (count > (catalog ? CATALOG_PAGE_SIZE : PAGE_SIZE))
            throw new IllegalArgumentException("Wireless snapshot exceeds page size");
        for (int i = 0; i < count; i++) {
            rows.add(
                new Row(
                    buffer.readInt(),
                    ByteBufUtils.readUTF8String(buffer),
                    ByteBufUtils.readUTF8String(buffer),
                    ByteBufUtils.readUTF8String(buffer),
                    buffer.readInt(),
                    buffer.readInt(),
                    buffer.readBoolean(),
                    buffer.readBoolean(),
                    buffer.readInt(),
                    buffer.readInt()));
        }
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeInt(window);
        buffer.writeInt(page);
        buffer.writeBoolean(catalog);
        buffer.writeInt(total);
        buffer.writeInt(number);
        buffer.writeInt(accessPoints);
        buffer.writeInt(loadedPoints);
        buffer.writeInt(usedChannels);
        buffer.writeInt(totalChannels);
        buffer.writeBoolean(accessPoint);
        buffer.writeBoolean(energyReceiver);
        buffer.writeBoolean(vacuum);
        buffer.writeByte(vacuumColor);
        buffer.writeDouble(transferRate);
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
            buffer.writeInt(row.accessPoints);
            buffer.writeInt(row.loadedPoints);
            buffer.writeBoolean(row.canDelete);
            buffer.writeBoolean(row.canJoin);
            buffer.writeInt(row.usedChannels);
            buffer.writeInt(row.totalChannels);
        }
    }

    public static final class Row {

        public final int number;
        public final String name;
        public final String network;
        public final String status;
        public final int accessPoints;
        public final int loadedPoints;
        public final boolean canDelete;
        public final boolean canJoin;
        public final int usedChannels;
        public final int totalChannels;

        public Row(int number, String name, String network, String status) {
            this(number, name, network, status, 0, 0, false);
        }

        public Row(int number, String name, String network, String status, int accessPoints, int loadedPoints,
            boolean canDelete) {
            this(number, name, network, status, accessPoints, loadedPoints, canDelete, false);
        }

        public Row(int number, String name, String network, String status, int accessPoints, int loadedPoints,
            boolean canDelete, boolean canJoin) {
            this(number, name, network, status, accessPoints, loadedPoints, canDelete, canJoin, 0, 0);
        }

        public Row(int number, String name, String network, String status, int accessPoints, int loadedPoints,
            boolean canDelete, boolean canJoin, int usedChannels, int totalChannels) {
            this.number = number;
            this.name = name;
            this.network = network;
            this.status = status;
            this.accessPoints = accessPoints;
            this.loadedPoints = loadedPoints;
            this.canDelete = canDelete;
            this.canJoin = canJoin;
            this.usedChannels = usedChannels;
            this.totalChannels = totalChannels;
        }
    }
}
