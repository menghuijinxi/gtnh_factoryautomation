package dev.gtnh.factoryautomation.network;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import io.netty.buffer.ByteBuf;

public final class WirelessRequest implements IMessage {

    public static final int LIST = 0;
    public static final int BIND = 1;
    public static final int UNBIND = 2;
    public static final int RENAME = 3;
    public static final int RETURN_HATCH = 4;
    public static final int DELETE = 5;
    public static final int JOIN = 6;
    public static final int OPEN_SELECTOR = 7;
    public static final int CATALOG = 8;
    public static final int CREATE = 9;
    public int window;
    public int action;
    public int page;
    public int number;
    public String search = "";
    public String name = "";
    public String network = "";

    public WirelessRequest() {}

    public static WirelessRequest coalesce(WirelessRequest previous, WirelessRequest next) {
        return lists(next.action) && previous != null && !lists(previous.action) ? previous : next;
    }

    public static boolean lists(int action) {
        return action == LIST || action == CATALOG;
    }

    public WirelessRequest(int window, int action, int page, String search, String network, int number, String name) {
        this.window = window;
        this.action = action;
        this.page = page;
        this.search = NetworkDirectory.cleanName(search);
        this.network = network == null ? "" : network;
        this.number = number;
        this.name = NetworkDirectory.cleanName(name);
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        window = buffer.readInt();
        action = buffer.readUnsignedByte();
        page = buffer.readInt();
        number = buffer.readInt();
        search = ByteBufUtils.readUTF8String(buffer);
        name = ByteBufUtils.readUTF8String(buffer);
        network = ByteBufUtils.readUTF8String(buffer);
        if (search.length() > NetworkDirectory.MAX_NAME || name.length() > NetworkDirectory.MAX_NAME
            || network.length() > 36) throw new IllegalArgumentException("Wireless request exceeds limits");
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeInt(window);
        buffer.writeByte(action);
        buffer.writeInt(page);
        buffer.writeInt(number);
        ByteBufUtils.writeUTF8String(buffer, search);
        ByteBufUtils.writeUTF8String(buffer, name);
        ByteBufUtils.writeUTF8String(buffer, network);
    }
}
