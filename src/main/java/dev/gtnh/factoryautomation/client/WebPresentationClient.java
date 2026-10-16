package dev.gtnh.factoryautomation.client;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.network.NetworkManager;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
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

/** Negotiated bounded upload lanes; native drawing stays on the render thread. */
@SideOnly(Side.CLIENT)
public final class WebPresentationClient {

    private static WebPresentationClient active;
    private static final AtomicInteger sequences = new AtomicInteger();
    private final ArrayBlockingQueue<WebPresentationNetwork.Packet> responses = new ArrayBlockingQueue<>(16);
    private final List<WebPresentationClient> lanes = new ArrayList<>();
    private int lane;
    private boolean pipeline;
    private java.util.Set<String> confirmedImages = new java.util.LinkedHashSet<>();
    private volatile boolean overflow;
    private final Executor encoder;
    private final Consumer<WebPresentationNetwork.Packet> transport;
    private final LongSupplier clock;
    private final TextReader textReader;

    interface TextReader {

        PresentationData read(JsonObject descriptor) throws Exception;
    }

    private WebPresentationClient() {
        this(
            packet -> WebPresentationNetwork.request(packet.sequence, packet.payload, packet.data),
            System::currentTimeMillis,
            descriptor -> new NativePresentationText(descriptor).data,
            new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(4), runnable -> {
                Thread thread = new Thread(runnable, "FactoryWebPresentationEncoder");
                thread.setDaemon(true);
                return thread;
            }));
    }

    WebPresentationClient(Consumer<WebPresentationNetwork.Packet> transport, LongSupplier clock, TextReader textReader,
        Executor encoder) {
        this.transport = transport;
        this.clock = clock;
        this.textReader = textReader;
        this.encoder = encoder;
    }

    private NetworkManager connection;
    private volatile int generation;
    private boolean enabled;
    private boolean known;
    private boolean waiting;
    private boolean delayedRetry;
    private Boolean toggleTarget;
    private boolean toggleSent;
    private int sequence;
    private long next;
    private long sent;
    private long nextMetrics;
    private JsonObject task;
    private JsonObject outgoing;
    private byte[] outgoingBytes = new byte[0];
    private byte[] png;
    private volatile Encoded encoded;
    private boolean encoding;
    private List<JsonObject> textTasks;
    private final List<JsonObject> textRows = new ArrayList<>();
    private String textToken;
    private int textIndex;
    private int textSent;

    public static void init() {
        active = new WebPresentationClient();
        FMLCommonHandler.instance()
            .bus()
            .register(active);
    }

    public static void receive(WebPresentationNetwork.Packet packet) {
        if (active != null) active.accept(packet);
    }

    public static boolean enabled() {
        return active != null && active.enabled;
    }

    public static boolean known() {
        return active != null && active.known;
    }

    public static boolean busy() {
        return active != null && !active.canToggle();
    }

    public static void toggle() {
        if (active != null) active.requestToggle();
    }

    boolean canToggle() {
        return known && toggleTarget == null;
    }

    void accept(WebPresentationNetwork.Packet packet) {
        if (!responses.offer(packet)) overflow = true;
    }

    void requestToggle() {
        if (!canToggle()) return;
        toggleTarget = !enabled;
        toggleSent = false;
        // A retry response has already finished on the server; no need to wait for another one.
        if (delayedRetry) waiting = delayedRetry = false;
        next = clock.getAsLong();
        cancelWork();
    }

    private void cancelWork() {
        ++generation;
        lanes.forEach(WebPresentationClient::cancelWork);
        lanes.clear();
        task = null;
        png = null;
        encoded = null;
        encoding = false;
        clearTexts();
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
            toggleTarget = null;
            toggleSent = false;
            task = outgoing = null;
            png = null;
            encoded = null;
            responses.clear();
            lanes.forEach(WebPresentationClient::cancelWork);
            lanes.clear();
            pipeline = overflow = false;
            confirmedImages.clear();
            clearTexts();
            next = 0;
        }
        if (connection == null || mc.thePlayer == null || mc.theWorld == null) return;
        advance();
    }

    void advance() {
        if (clock.getAsLong() >= nextMetrics) {
            nextMetrics = clock.getAsLong() + 60000;
            String metrics = dev.gtnh.webaccount.WebPerformance.summary();
            if (!metrics.isEmpty()) FactoryAutomation.LOG.info("Web presentation count/total/max: {}", metrics);
        }
        advanceOne();
        if (pipeline && known && enabled && toggleTarget == null) {
            if (lanes.isEmpty()) for (int n = 1; n < 3; n++) {
                WebPresentationClient worker = new WebPresentationClient(transport, clock, textReader, encoder);
                worker.confirmedImages = confirmedImages;
                worker.lane = n;
                worker.enabled = worker.known = worker.pipeline = true;
                lanes.add(worker);
            }
            for (WebPresentationClient worker : lanes) worker.advanceOne();
        }
    }

    private void advanceOne() {
        if (overflow) {
            overflow = false;
            responses.clear();
            known = waiting = false;
            cancelWork();
        }
        long now = clock.getAsLong();
        for (WebPresentationNetwork.Packet packet; (packet = responses.poll()) != null;) {
            for (WebPresentationClient worker : lanes) if (worker.sequence == packet.sequence) {
                worker.accept(packet);
                break;
            }
            if (packet.sequence == sequence && waiting) {
                dev.gtnh.webaccount.WebPerformance.record("image.roundtrip", (now - sent) * 1000000);
                handle(packet, now);
            }
        }
        if (waiting && now - sent > 30000) {
            waiting = delayedRetry = false;
            known = false;
            toggleSent = false;
            cancelWork();
            next = now + 5000;
        }
        if (toggleTarget != null) {
            if (!waiting && now >= next) {
                JsonObject input = new JsonObject();
                input.addProperty("action", "toggle");
                input.addProperty("enabled", toggleTarget);
                toggleSent = true;
                send(input, new byte[0]);
            }
            return;
        }
        if (delayedRetry && now >= next) {
            delayedRetry = false;
            send(outgoing, outgoingBytes);
        }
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
                    send(
                        input,
                        pipeline && !confirmedImages.contains(result.imageHash)
                            ? Arrays.copyOf(png, Math.min(png.length, PresentationData.CHUNK))
                            : new byte[0]);
                }
            }
        }
        if (waiting || encoding || task != null || now < next) return;
        if (textTasks != null && enabled) {
            prepareTexts();
            return;
        }
        if (!known || enabled) {
            JsonObject input = new JsonObject();
            input.addProperty("action", known || lane != 0 ? "poll" : "hello");
            if (!known) {
                input.addProperty("pipeline", true);
                input.addProperty("textSync", lane == 0);
                input.addProperty("recipeCategories", true);
                input.addProperty("aeResources", true);
            }
            send(input, new byte[0]);
        }
    }

    private void handle(WebPresentationNetwork.Packet packet, long now) {
        waiting = false;
        try {
            JsonObject input = new JsonParser().parse(packet.payload)
                .getAsJsonObject();
            if (toggleTarget != null) {
                // The in-flight data response only releases the transport. Control always goes next.
                next = now;
                if (!toggleSent) return;
                if (input.has("enabled") && !input.has("error")) {
                    enabled = input.get("enabled")
                        .getAsBoolean();
                    known = true;
                    if (enabled == toggleTarget) toggleTarget = null;
                    toggleSent = false;
                    return;
                }
                toggleSent = false;
                next = now + (input.has("retryAfterMs") ? Math.max(
                    1,
                    Math.min(
                        5000,
                        input.get("retryAfterMs")
                            .getAsLong()))
                    : 1000);
                return;
            }
            if (input.has("error")) {
                String reason = input.get("error")
                    .getAsString();
                if (reason.equals("presentation_busy")) {
                    retry(now, input);
                    return;
                }
                if (reason.equals("presentation_unavailable") || reason.equals("presentation_loading")) known = false;
                if (reason.equals("presentation_disabled")) enabled = false;
                FactoryAutomation.LOG.warn("Web item presentation synchronization deferred: {}", reason);
                cancelWork();
                next = now + 10000;
                return;
            }
            if (input.has("retry")) {
                retry(now, input);
                return;
            }
            if (input.has("pipeline")) pipeline = input.get("pipeline")
                .getAsInt() >= 3;
            if (input.has("done")) {
                if (outgoing != null && outgoing.has("imageHash")) {
                    if (confirmedImages.size() >= 1024) confirmedImages.remove(
                        confirmedImages.iterator()
                            .next());
                    confirmedImages.add(
                        outgoing.get("imageHash")
                            .getAsString());
                } else if (png != null) {
                    if (confirmedImages.size() >= 1024) confirmedImages.remove(
                        confirmedImages.iterator()
                            .next());
                    confirmedImages.add(PresentationData.hash(png));
                }
                task = null;
                png = null;
                next = now;
            }
            if (input.has("enabled")) {
                enabled = input.get("enabled")
                    .getAsBoolean();
                known = true;
            }
            if (input.has("texts")) {
                textTasks = new ArrayList<>();
                for (JsonElement row : input.getAsJsonArray("texts")) textTasks.add(row.getAsJsonObject());
                textToken = input.get("textToken")
                    .getAsString();
                textIndex = 0;
                next = now;
            } else if (input.has("textsDone")) {
                textRows.subList(0, textSent)
                    .clear();
                textSent = 0;
                if (input.get("textsDone")
                    .getAsBoolean()) clearTexts();
                next = now;
            } else if (input.has("task")) task = input.getAsJsonObject("task");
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
                next = now;
            } else next = now + 500;
        } catch (RuntimeException invalid) {
            FactoryAutomation.LOG.warn("Invalid web item presentation response; synchronization will resume", invalid);
            cancelWork();
            next = now + 10000;
        }
    }

    private void retry(long now, JsonObject input) {
        long delay = input.has("retryAfterMs") ? Math.max(
            1,
            Math.min(
                5000,
                input.get("retryAfterMs")
                    .getAsLong()))
            : 1000;
        next = now + delay;
        waiting = true;
        sent = now;
        delayedRetry = true;
    }

    @SubscribeEvent
    public void render(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || connection == null) return;
        long deadline = System.nanoTime() + 4000000;
        renderOne();
        for (WebPresentationClient worker : lanes) {
            if (System.nanoTime() >= deadline) break;
            worker.renderOne();
        }
    }

    private void renderOne() {
        if (toggleTarget != null || task == null || encoding || waiting || png != null || !enabled) return;
        long started = System.nanoTime();
        try {
            NativePresentationText text = new NativePresentationText(task);
            PresentationData data = text.data;
            BufferedImage image = text.category != null ? text.category.render()
                : NativePresentationRenderer.render(text.item, text.fluid, text.resourceDraw);
            encodeImage(image, data);
        } catch (Exception | LinkageError unavailable) {
            FactoryAutomation.LOG.warn(
                "Could not generate a requested web item presentation ({})",
                task.get("presentationKey"),
                unavailable);
            fail();
        } finally {
            dev.gtnh.webaccount.WebPerformance.record("image.render", System.nanoTime() - started);
        }
    }

    void encodeImage(BufferedImage image, PresentationData data) {
        int epoch = generation;
        encoding = true;
        encoder.execute(() -> {
            long started = System.nanoTime();
            try {
                BufferedImage scaled = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
                java.awt.Graphics2D graphics = scaled.createGraphics();
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                graphics.drawImage(image, 0, 0, 128, 128, null);
                graphics.dispose();
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                ImageIO.write(scaled, "png", output);
                byte[] bytes = output.toByteArray();
                if (bytes.length > PresentationData.MAX_PNG) throw new IllegalArgumentException();
                if (epoch == generation) encoded = new Encoded(epoch, bytes, data, false);
            } catch (Exception invalid) {
                FactoryAutomation.LOG.warn("Could not encode a requested web item presentation", invalid);
                if (epoch == generation) encoded = new Encoded(epoch, null, null, true);
            } finally {
                dev.gtnh.webaccount.WebPerformance.record("image.encode", System.nanoTime() - started);
            }
        });
    }

    private void clearTexts() {
        textTasks = null;
        textRows.clear();
        textToken = null;
        textIndex = textSent = 0;
    }

    private void prepareTexts() {
        long deadline = System.nanoTime() + 2000000;
        for (int n = 0; n < 32 && textIndex < textTasks.size() && System.nanoTime() < deadline; n++) {
            JsonObject descriptor = textTasks.get(textIndex++);
            JsonObject row;
            try {
                PresentationData data = textReader.read(descriptor);
                row = data.json();
                row.addProperty("textHash", data.textHash);
            } catch (Exception | LinkageError unsupported) {
                row = new JsonObject();
                row.addProperty("missing", true);
            }
            row.add("presentationKey", descriptor.get("presentationKey"));
            textRows.add(row);
        }
        if (textIndex < textTasks.size()) return;
        JsonArray rows = new JsonArray();
        int bytes = 2;
        for (JsonObject row : textRows) {
            int length = row.toString()
                .getBytes(StandardCharsets.UTF_8).length + 1;
            if (bytes + length > PresentationData.CHUNK) break;
            rows.add(row);
            bytes += length;
        }
        textSent = rows.size();
        JsonObject input = new JsonObject();
        input.addProperty("action", "texts");
        input.addProperty("token", textToken);
        send(
            input,
            rows.toString()
                .getBytes(StandardCharsets.UTF_8));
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
        if (lane != 0) input.addProperty("lane", lane);
        outgoing = input;
        outgoingBytes = bytes;
        waiting = true;
        sent = clock.getAsLong();
        sequence = sequences.incrementAndGet();
        transport.accept(new WebPresentationNetwork.Packet(sequence, input.toString(), bytes));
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
