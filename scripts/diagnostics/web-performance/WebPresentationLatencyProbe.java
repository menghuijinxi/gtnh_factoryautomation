package dev.gtnh.factoryautomation.client;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.gtnh.factoryautomation.network.WebPresentationNetwork;
import dev.gtnh.webaccount.PresentationData;

/** Drives the production client scheduler against an explicitly simulated, delayed server. */
public final class WebPresentationLatencyProbe {

    private static final int IMAGES = 15;
    private final ArrayDeque<Delivery> replies = new ArrayDeque<>();
    private final Map<String, Integer> actions = new LinkedHashMap<>();
    private final int roundTrip;
    private final boolean backgroundTexts;
    private final PresentationData text;
    private final WebPresentationClient client;
    private long now = 100000;
    private int uploaded;
    private int delivered;
    private int textRemaining;
    private int textBatches;
    private int imageBytes;
    private int textBytes;
    private boolean preferText;
    private final boolean modern;
    private int issued;
    private int iconsSinceText;

    private WebPresentationLatencyProbe(int roundTrip, boolean backgroundTexts, boolean modern) {
        this.modern = modern;
        this.roundTrip = roundTrip;
        this.backgroundTexts = backgroundTexts;
        text = new PresentationData("Simulated catalog entry", Collections.nCopies(7,
            String.join("", Collections.nCopies(200, "x"))));
        client = new WebPresentationClient(this::send, () -> now, descriptor -> text, Runnable::run);
    }

    private void send(WebPresentationNetwork.Packet packet) {
        if (delivered == IMAGES) return;
        JsonObject input = new JsonParser().parse(packet.payload).getAsJsonObject();
        String action = input.get("action").getAsString();
        actions.merge(action, 1, Integer::sum);
        JsonObject reply = new JsonObject();
        if (action.equals("hello")) { reply.addProperty("enabled", true); if(modern)reply.addProperty("pipeline",3); }
        else if (action.equals("poll")) {
            if (backgroundTexts && preferText && (!modern || iconsSinceText >= 4) && (!input.has("lane") || input.get("lane").getAsInt()==0)) {
                preferText = false;
                textBatches++;
                iconsSinceText = 0;
                textRemaining = modern ? 8 : 32;
                JsonArray tasks = new JsonArray();
                for (int i = 0; i < textRemaining; i++) {
                    JsonObject task = new JsonObject();
                    task.addProperty("presentationKey", PresentationData.hash(
                        (textBatches + ":" + i).getBytes(StandardCharsets.UTF_8)));
                    tasks.add(task);
                }
                reply.add("texts", tasks);
                reply.addProperty("textToken", "text-" + textBatches);
            } else {
                assign(reply);
            }
        } else if (action.equals("begin")) {
            if(modern) {
                imageBytes += packet.data.length;uploaded++;iconsSinceText++;preferText=true;
                reply.addProperty("done",true);
                if(!backgroundTexts || iconsSinceText<4 || input.has("lane"))assign(reply);
            } else {
                reply.addProperty("upload", true);
                reply.addProperty("offset", 0);
            }
        } else if (action.equals("chunk")) {
            imageBytes += packet.data.length;
            uploaded++;
            preferText = true;
            reply.addProperty("done", true);
        } else if (action.equals("texts")) {
            textBytes += packet.data.length;
            textRemaining -= new JsonParser().parse(new String(packet.data, StandardCharsets.UTF_8))
                .getAsJsonArray().size();
            reply.addProperty("textsDone", textRemaining == 0);
        } else throw new AssertionError("Unexpected action: " + action);
        replies.add(new Delivery(now + roundTrip, packet.sequence, reply));
    }

    private void assign(JsonObject reply) {
        if(issued>=IMAGES)return;
        JsonObject task=new JsonObject();task.addProperty("token","image-"+issued++);reply.add("task",task);
    }

    @SuppressWarnings("unchecked")
    private void encodeReady() throws Exception {
        java.util.List<WebPresentationClient> workers=new java.util.ArrayList<>();workers.add(client);
        java.lang.reflect.Field lanes=WebPresentationClient.class.getDeclaredField("lanes");lanes.setAccessible(true);
        workers.addAll((java.util.List<WebPresentationClient>)lanes.get(client));
        for(WebPresentationClient worker:workers) {
            java.lang.reflect.Field taskField=WebPresentationClient.class.getDeclaredField("task");taskField.setAccessible(true);
            JsonObject task=(JsonObject)taskField.get(worker);if(task==null)continue;
            boolean ready=true;
            for(String name:new String[]{"waiting","encoding","png"}) {
                java.lang.reflect.Field field=WebPresentationClient.class.getDeclaredField(name);field.setAccessible(true);
                Object value=field.get(worker);if(value instanceof Boolean ? (Boolean)value : value!=null)ready=false;
            }
            if(ready){int id=Integer.parseInt(task.get("token").getAsString().substring(6));
                BufferedImage image=new BufferedImage(128,128,BufferedImage.TYPE_INT_ARGB);
                image.setRGB(id,id,0xff000000|id);
                worker.encodeImage(image,new PresentationData("Icon "+id,Collections.emptyList()));
            }
        }
    }

    private JsonObject run() throws Exception {
        long start = now;
        for (; now - start < 300000; now += 50) {
            Delivery delivery = replies.peek();
            boolean render = false;
            if (delivery != null && delivery.due <= now) {
                replies.remove();
                client.accept(new WebPresentationNetwork.Packet(delivery.sequence, delivery.reply.toString(), new byte[0]));
                render = delivery.reply.has("task");
                if (delivery.reply.has("done")) delivered++;
            }
            client.advance();
            if (delivered == IMAGES) break;
            encodeReady();
        }
        if (delivered != IMAGES) throw new AssertionError("Simulation stalled");
        JsonObject result = new JsonObject();
        result.addProperty("protocol",modern ? "pipeline-inline" : "legacy");
        result.addProperty("roundTripMs", roundTrip);
        result.addProperty("backgroundTexts", backgroundTexts);
        result.addProperty("images", delivered);
        result.addProperty("simulatedElapsedMs", now - start);
        result.addProperty("imageBytes", imageBytes);
        result.addProperty("textBytes", textBytes);
        result.addProperty("textBatches", textBatches);
        JsonObject counts = new JsonObject();
        actions.forEach(counts::addProperty);
        result.add("actions", counts);
        return result;
    }

    public static void main(String[] args) throws Exception {
        JsonArray results = new JsonArray();
        for (int roundTrip : new int[] { 100, 250, 400 })
            for (boolean texts : new boolean[] { false, true })
                for(boolean modern:new boolean[]{false,true})
                    results.add(new WebPresentationLatencyProbe(roundTrip, texts, modern).run());
        System.out.println(results);
    }

    private static final class Delivery {
        final long due;
        final int sequence;
        final JsonObject reply;

        Delivery(long due, int sequence, JsonObject reply) {
            this.due = due;
            this.sequence = sequence;
            this.reply = reply;
        }
    }
}
