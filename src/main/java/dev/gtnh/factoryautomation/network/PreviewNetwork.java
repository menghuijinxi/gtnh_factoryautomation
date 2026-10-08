package dev.gtnh.factoryautomation.network;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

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
import dev.gtnh.factoryautomation.item.ToolSettings;
import dev.gtnh.factoryautomation.upgrade.UpgradePreview;
import dev.gtnh.factoryautomation.upgrade.UpgradeService;

/** Network handlers only enqueue; world and material queries run on the server tick thread. */
public final class PreviewNetwork {

    private static SimpleNetworkWrapper channel;
    private static final PreviewNetwork SERVER = new PreviewNetwork();
    private final Map<NetHandlerPlayServer, PreviewRequest> pending = new ConcurrentHashMap<>();
    private final Map<NetHandlerPlayServer, Long> lastQuery = new WeakHashMap<>();
    private long ticks;

    private PreviewNetwork() {}

    public static void init() {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("factorypreview");
        channel.registerMessage(RequestHandler.class, PreviewRequest.class, 0, Side.SERVER);
        channel.registerMessage(ResponseHandler.class, PreviewResponse.class, 1, Side.CLIENT);
        FMLCommonHandler.instance()
            .bus()
            .register(SERVER);
    }

    public static void request(PreviewRequest request) {
        channel.sendToServer(request);
    }

    public static void clearServer() {
        SERVER.pending.clear();
        SERVER.lastQuery.clear();
        SERVER.ticks = 0;
    }

    public static final class RequestHandler implements IMessageHandler<PreviewRequest, IMessage> {

        @Override
        public IMessage onMessage(PreviewRequest request, MessageContext context) {
            // At most one queued request per connection; later aim changes replace stale work.
            SERVER.pending.put(context.getServerHandler(), request);
            return null;
        }
    }

    public static final class ResponseHandler implements IMessageHandler<PreviewResponse, IMessage> {

        @Override
        public IMessage onMessage(PreviewResponse response, MessageContext context) {
            FactoryAutomation.proxy.receivePreview(response);
            return null;
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ticks++;
        for (Map.Entry<NetHandlerPlayServer, PreviewRequest> entry : pending.entrySet()) {
            NetHandlerPlayServer connection = entry.getKey();
            if (!connection.netManager.isChannelOpen()) {
                pending.remove(connection);
                lastQuery.remove(connection);
                continue;
            }
            Long previous = lastQuery.get(connection);
            if (previous != null && ticks - previous < 5) continue;
            PreviewRequest request = entry.getValue();
            if (!pending.remove(connection, request)) continue;
            lastQuery.put(connection, ticks);
            respond(connection.playerEntity, request);
        }
    }

    private void respond(EntityPlayerMP player, PreviewRequest request) {
        UpgradeService service = FactoryAutomation.instance.getUpgrades();
        ItemStack held = player.getHeldItem();
        if (service == null || held == null
            || held.getItem() != FactoryAutomation.commandItem
            || player.isDead
            || request.slot != player.inventory.currentItem
            || request.dimension != player.dimension) return;
        ToolSettings settings = ToolSettings.read(held);
        if (!settings.preview() || request.flags != settings.flags() || request.chainRadius != settings.chainRadius())
            return;
        double reach = player.theItemInWorldManager.getBlockReachDistance();
        if (player.getDistanceSq(request.position.x + 0.5, request.position.y + 0.5, request.position.z + 0.5)
            > (reach + 1) * (reach + 1)
            || !player.worldObj.blockExists(request.position.x, request.position.y, request.position.z)) return;
        Vec3 start = Vec3.createVectorHelper(player.posX, player.posY + player.getEyeHeight(), player.posZ);
        Vec3 look = player.getLook(1);
        MovingObjectPosition hit = player.worldObj
            .rayTraceBlocks(start, start.addVector(look.xCoord * reach, look.yCoord * reach, look.zCoord * reach));
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || hit.blockX != request.position.x
            || hit.blockY != request.position.y
            || hit.blockZ != request.position.z) return;
        try {
            UpgradePreview preview = service
                .preview(player, request.position, settings.connected(), settings.direction(), settings.chainRadius());
            channel.sendTo(new PreviewResponse(request, preview, player.capabilities.isCreativeMode), player);
        } catch (RuntimeException e) {
            FactoryAutomation.LOG.debug("Could not query target HUD materials at {}", request.position, e);
        }
    }
}
