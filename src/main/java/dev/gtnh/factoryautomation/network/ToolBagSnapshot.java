package dev.gtnh.factoryautomation.network;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagSession;
import io.netty.buffer.ByteBuf;

/** Full contents travel only when opening the wheel or changing the equipped selection. */
public final class ToolBagSnapshot implements IMessage {

    public int request = -1;
    public String ticket = "";
    public int playerSlot;
    public int selectedSlot = -1;
    public String token = "";
    public ItemStack bag;
    public ItemStack equipped;

    public ToolBagSnapshot() {}

    public ToolBagSnapshot(int request, String ticket, int playerSlot, ItemStack bag, ToolBagSession session,
        ItemStack equipped) {
        this.request = request;
        this.ticket = ticket;
        this.playerSlot = playerSlot;
        this.bag = ItemStack.copyItemStack(bag);
        this.equipped = ToolBagSession.plain(equipped);
        if (session != null) {
            selectedSlot = session.selectedSlot;
            token = session.token;
        }
    }

    public ItemStack[] items() {
        ItemStack[] items = new ItemStack[ToolBagContents.SIZE];
        ToolBagContents contents = ToolBagContents.read(bag);
        for (int i = 0; i < items.length; i++) items[i] = ItemStack.copyItemStack(contents.get(i));
        if (ToolBagContents.validSlot(selectedSlot)) items[selectedSlot] = ItemStack.copyItemStack(equipped);
        return items;
    }

    public ToolBagSession session() {
        if (bag == null || token.isEmpty()) return null;
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("bag", bag.writeToNBT(new NBTTagCompound()));
        tag.setString("token", token);
        tag.setInteger("playerSlot", playerSlot);
        tag.setInteger("selectedSlot", selectedSlot);
        return ToolBagSession.read(tag);
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        request = buffer.readInt();
        ticket = ByteBufUtils.readUTF8String(buffer);
        playerSlot = buffer.readUnsignedByte();
        selectedSlot = buffer.readByte();
        token = ByteBufUtils.readUTF8String(buffer);
        bag = ByteBufUtils.readItemStack(buffer);
        equipped = ByteBufUtils.readItemStack(buffer);
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeInt(request);
        ByteBufUtils.writeUTF8String(buffer, ticket);
        buffer.writeByte(playerSlot);
        buffer.writeByte(selectedSlot);
        ByteBufUtils.writeUTF8String(buffer, token);
        ByteBufUtils.writeItemStack(buffer, bag);
        ByteBufUtils.writeItemStack(buffer, equipped);
    }
}
