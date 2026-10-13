package dev.gtnh.factoryautomation.client;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.network.WebPresentationNetwork;
import dev.gtnh.webaccount.PresentationData;

/** One in-flight item. Render on the render thread; encode/hash in a bounded background worker. */
@SideOnly(Side.CLIENT)
public final class WebPresentationClient {

    private static WebPresentationClient active;
    private final AtomicReference<WebPresentationNetwork.Packet> response = new AtomicReference<>();
    private final ThreadPoolExecutor encoder = new ThreadPoolExecutor(
        1,
        1,
        0,
        TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(1),
        runnable -> {
            Thread thread = new Thread(runnable, "FactoryWebPresentationEncoder");
            thread.setDaemon(true);
            return thread;
        });
    private NetworkManager connection;
    private volatile int generation;
    private boolean enabled;
    private boolean known;
    private boolean waiting;
    private boolean delayedRetry;
    private int sequence;
    private long next;
    private long sent;
    private JsonObject task;
    private JsonObject outgoing;
    private byte[] outgoingBytes = new byte[0];
    private byte[] png;
    private volatile Encoded encoded;
    private boolean encoding;

    public static void init() {
        active = new WebPresentationClient();
        FMLCommonHandler.instance()
            .bus()
            .register(active);
    }

    public static void receive(WebPresentationNetwork.Packet packet) {
        if (active != null) active.response.set(packet);
    }

    public static boolean enabled() {
        return active != null && active.enabled;
    }

    public static boolean known() {
        return active != null && active.known;
    }

    public static boolean busy() {
        return active != null && active.waiting;
    }

    public static void toggle() {
        if (active == null || !active.known || active.waiting) return;
        ++active.generation;
        active.task = null;
        active.png = null;
        active.encoded = null;
        active.encoding = false;
        JsonObject input = new JsonObject();
        input.addProperty("action", "toggle");
        input.addProperty("enabled", !active.enabled);
        active.send(input, new byte[0]);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        NetworkManager current = mc.getNetHandler() == null ? null
            : mc.getNetHandler()
                .getNetworkManager();
        if (current != connection) {
            connection = current;
            ++generation;
            enabled = known = waiting = encoding = delayedRetry = false;
            task = outgoing = null;
            png = null;
            encoded = null;
            response.set(null);
            next = 0;
        }
        if (connection == null || mc.thePlayer == null || mc.theWorld == null) return;
        long now = System.currentTimeMillis();
        WebPresentationNetwork.Packet packet = response.getAndSet(null);
        if (packet != null && packet.sequence == sequence && waiting) handle(packet, now);
        Encoded result = encoded;
        if (result != null) {
            encoded = null;
            if (result.generation == generation && task != null) {
                encoding = false;
                if (result.error) fail();
                else {
                    png = result.png;
                    JsonObject input = result.data.json();
                    input.addProperty("action", "begin");
                    input.addProperty(
                        "token",
                        task.get("token")
                            .getAsString());
                    input.addProperty("imageHash", result.imageHash);
                    input.addProperty("textHash", result.data.textHash);
                    input.addProperty("size", png.length);
                    send(input, new byte[0]);
                }
            }
        }
        if (waiting && now - sent > 30000) {
            waiting = delayedRetry = false;
            known = false;
            task = null;
            png = null;
            next = now + 5000;
        }
        if (waiting || encoding || task != null || now < next) return;
        if (!known || enabled) {
            JsonObject input = new JsonObject();
            input.addProperty("action", known ? "poll" : "hello");
            send(input, new byte[0]);
        }
    }

    private void handle(WebPresentationNetwork.Packet packet, long now) {
        waiting = false;
        try {
            JsonObject input = new JsonParser().parse(packet.payload)
                .getAsJsonObject();
            if (input.has("error")) {
                String reason = input.get("error")
                    .getAsString();
                if (reason.equals("presentation_unavailable") || reason.equals("presentation_loading")) known = false;
                task = null;
                png = null;
                next = now + 10000;
                return;
            }
            if (input.has("retry")) {
                next = now + 1000;
                waiting = true;
                sent = now;
                delayedRetry = true;
                return;
            }
            if (input.has("enabled")) {
                enabled = input.get("enabled")
                    .getAsBoolean();
                known = true;
            }
            if (input.has("task")) task = input.getAsJsonObject("task");
            else if (input.has("upload") || input.has("offset")) {
                int offset = input.get("offset")
                    .getAsInt();
                if (task == null || png == null || offset < 0 || offset >= png.length)
                    throw new IllegalArgumentException();
                JsonObject chunk = new JsonObject();
                chunk.addProperty("action", "chunk");
                chunk.addProperty(
                    "token",
                    task.get("token")
                        .getAsString());
                chunk.addProperty("offset", offset);
                send(chunk, Arrays.copyOfRange(png, offset, Math.min(png.length, offset + PresentationData.CHUNK)));
            } else if (input.has("done")) {
                task = null;
                png = null;
                next = now + 1000;
            } else next = now + 2000;
        } catch (RuntimeException invalid) {
            task = null;
            png = null;
            next = now + 10000;
        }
    }

    @SubscribeEvent
    public void render(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || connection == null) return;
        if (delayedRetry && System.currentTimeMillis() >= next) {
            delayedRetry = false;
            send(outgoing, outgoingBytes);
        }
        if (task == null || encoding || waiting || png != null || !enabled) return;
        try {
            ItemStack item = null;
            FluidStack fluid = null;
            NBTTagCompound tag = task.has("nbt") ? CompressedStreamTools.func_152457_a(
                java.util.Base64.getDecoder()
                    .decode(
                        task.get("nbt")
                            .getAsString()),
                new net.minecraft.nbt.NBTSizeTracker(1048576)) : null;
            List<String> lines = new ArrayList<>();
            String name;
            if (task.has("fluid")) {
                net.minecraftforge.fluids.Fluid definition = FluidRegistry.getFluid(
                    task.get("fluid")
                        .getAsString());
                if (definition == null) throw new IllegalArgumentException();
                fluid = new FluidStack(definition, 1000, tag);
                name = fluid.getLocalizedName();
            } else {
                Item definition = (Item) Item.itemRegistry.getObject(
                    task.get("registry")
                        .getAsString());
                if (definition == null) throw new IllegalArgumentException();
                item = new ItemStack(
                    definition,
                    1,
                    task.get("meta")
                        .getAsInt());
                item.setTagCompound(tag);
                List<?> tooltip = item.getTooltip(Minecraft.getMinecraft().thePlayer, false);
                name = tooltip.isEmpty() ? item.getDisplayName() : String.valueOf(tooltip.get(0));
                for (int i = 1; i < tooltip.size() && lines.size() < 24; i++) {
                    String line = String.valueOf(tooltip.get(i));
                    lines.add(line.length() > 256 ? line.substring(0, 256) : line);
                }
            }
            if (name.length() > 256) name = name.substring(0, 256);
            PresentationData data = new PresentationData(name, lines);
            BufferedImage image = NativePresentationRenderer.render(item, fluid);
            int epoch = generation;
            encoding = true;
            encoder.execute(() -> {
                try {
                    BufferedImage scaled = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
                    java.awt.Graphics2D graphics = scaled.createGraphics();
                    graphics
                        .setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    graphics.drawImage(image, 0, 0, 128, 128, null);
                    graphics.dispose();
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    ImageIO.write(scaled, "png", output);
                    byte[] bytes = output.toByteArray();
                    if (bytes.length > PresentationData.MAX_PNG) throw new IllegalArgumentException();
                    if (epoch == generation) encoded = new Encoded(epoch, bytes, data, false);
                } catch (Exception invalid) {
                    if (epoch == generation) encoded = new Encoded(epoch, null, null, true);
                }
            });
        } catch (Exception | LinkageError unavailable) {
            FactoryAutomation.LOG.debug("Could not generate a requested web item presentation", unavailable);
            fail();
        }
    }

    private void fail() {
        encoding = false;
        JsonObject input = new JsonObject();
        input.addProperty("action", "fail");
        input.addProperty(
            "token",
            task.get("token")
                .getAsString());
        send(input, new byte[0]);
    }

    private void send(JsonObject input, byte[] bytes) {
        outgoing = input;
        outgoingBytes = bytes;
        waiting = true;
        sent = System.currentTimeMillis();
        WebPresentationNetwork.request(++sequence, input.toString(), bytes);
    }

    private static final class Encoded {

        final int generation;
        final byte[] png;
        final String imageHash;
        final PresentationData data;
        final boolean error;

        Encoded(int generation, byte[] png, PresentationData data, boolean error) {
            this.generation = generation;
            this.png = png;
            this.data = data;
            this.error = error;
            imageHash = png == null ? "" : PresentationData.hash(png);
        }
    }
}
