package dev.gtnh.factoryautomation.network;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;
import dev.gtnh.factoryautomation.toolbag.ToolBagSession;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class ToolBagLifecycleTest {

    private SimpleNetworkWrapper previous;
    private CapturingChannel channel;

    @Before
    public void setup() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
        previous = (SimpleNetworkWrapper) field(ToolBagNetwork.class, "channel").get(null);
        channel = allocate(CapturingChannel.class);
        field(ToolBagNetwork.class, "channel").set(null, channel);
    }

    @After
    public void cleanup() throws Exception {
        field(ToolBagNetwork.class, "channel").set(null, previous);
        ToolBagNetwork.clear();
        ToolBagRuntime.clear();
    }

    @Test
    public void dimensionChangeResendsCustodyAndActualRemainingItemWithoutRepacking() throws Exception {
        EntityPlayerMP server = player();
        ToolBagSession active = equip(server);
        ItemStack held = server.getHeldItem();
        held.stackSize = 3;
        held.getTagCompound()
            .setInteger("charge", 12345);
        new ToolBagRuntime().changedDimension(new PlayerEvent.PlayerChangedDimensionEvent(server, 0, 181));
        assertSame(held, server.getHeldItem());
        assertSame(active, ToolBagRuntime.session(server));
        assertTrue(
            channel.snapshot.session()
                .owns(held));
        assertEquals(3, channel.snapshot.items()[0].stackSize);
        assertEquals(
            12345,
            channel.snapshot.items()[0].getTagCompound()
                .getInteger("charge"));
        assertNull(
            ToolBagContents.read(channel.snapshot.bag)
                .get(0));

        EntityPlayerMP client = player();
        client.inventory.currentItem = 2;
        client.inventory.setInventorySlotContents(2, held.copy());
        assertFalse(ToolBagRuntime.hasHeldBag(client));
        ToolBagRuntime.applySnapshot(client, channel.snapshot.session());
        assertTrue(ToolBagRuntime.hasHeldBag(client));
        assertTrue(ToolBagRuntime.select(server, 1));
        assertEquals(
            3,
            ToolBagContents.read(ToolBagRuntime.session(server).bag)
                .get(0).stackSize);
    }

    @Test
    public void respawnRecoversPersistedSessionIntoReplacementPlayerAndSynchronizesIt() throws Exception {
        EntityPlayerMP original = player();
        ToolBagSession active = equip(original);
        EntityPlayerMP replacement = player();
        replacement.inventory.currentItem = original.inventory.currentItem;
        replacement.inventory.setInventorySlotContents(
            2,
            original.getHeldItem()
                .copy());
        replacement.getEntityData()
            .setTag(
                EntityPlayer.PERSISTED_NBT_TAG,
                original.getEntityData()
                    .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
                    .copy());
        new ToolBagRuntime().respawn(new PlayerEvent.PlayerRespawnEvent(replacement));
        assertSame(replacement, channel.recipient);
        assertEquals(active.token, channel.snapshot.token);
        assertTrue(
            channel.snapshot.session()
                .owns(replacement.getHeldItem()));
        assertTrue(ToolBagRuntime.hasHeldBag(replacement));
        assertNull(
            ToolBagContents.read(channel.snapshot.bag)
                .get(0));
    }

    @Test
    public void dimensionChangeClearsOldWheelTicketAndPendingSelectionAndSendsEmptyState() throws Exception {
        EntityPlayerMP server = player();
        ItemStack bag = ToolBagTestItems.bag();
        Map<Object, Object> tickets = map("tickets"), pending = map("pending");
        tickets.put(server, new ToolBagNetwork.WheelTicket(2, bag, null));
        pending.put(server.playerNetServerHandler, new ToolBagRequest(ToolBagRequest.SELECT, 1, 2, 0, "old"));
        new ToolBagRuntime().changedDimension(new PlayerEvent.PlayerChangedDimensionEvent(server, 181, 0));
        assertFalse(tickets.containsKey(server));
        assertFalse(pending.containsKey(server.playerNetServerHandler));
        assertNull(channel.snapshot.session());
        assertNull(channel.snapshot.bag);
    }

    private static ToolBagSession equip(EntityPlayerMP player) {
        ItemStack bag = ToolBagTestItems.bag();
        ToolBagContents contents = new ToolBagContents();
        contents.set(0, ToolBagTestItems.ordinary(7));
        contents.set(1, ToolBagTestItems.tool());
        contents.write(bag);
        ToolBagSession active = new ToolBagSession(bag, 2);
        player.inventory.currentItem = 2;
        player.inventory.setInventorySlotContents(2, active.select(0, null));
        ToolBagRuntime.applySnapshot(player, active);
        return active;
    }

    private static EntityPlayerMP player() throws Exception {
        EntityPlayerMP player = ToolBagTestItems.player();
        player.setEntityId(System.identityHashCode(player));
        player.playerNetServerHandler = allocate(NetHandlerPlayServer.class);
        field(NetHandlerPlayServer.class, "netManager")
            .set(player.playerNetServerHandler, allocate(OpenConnection.class));
        return player;
    }

    @SuppressWarnings("unchecked")
    private static Map<Object, Object> map(String name) throws Exception {
        return (Map<Object, Object>) field(ToolBagNetwork.class, name).get(null);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        return type
            .cast(((sun.misc.Unsafe) field(sun.misc.Unsafe.class, "theUnsafe").get(null)).allocateInstance(type));
    }

    private static final class CapturingChannel extends SimpleNetworkWrapper {

        private ToolBagSnapshot snapshot;
        private EntityPlayerMP recipient;

        private CapturingChannel() {
            super("toolbag_lifecycle_test");
        }

        @Override
        public void sendTo(IMessage message, EntityPlayerMP player) {
            snapshot = (ToolBagSnapshot) message;
            recipient = player;
        }
    }

    private static final class OpenConnection extends NetworkManager {

        private OpenConnection() {
            super(false);
        }

        @Override
        public boolean isChannelOpen() {
            return true;
        }
    }
}
