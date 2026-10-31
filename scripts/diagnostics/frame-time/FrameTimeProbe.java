package dev.gtnh.frameprobe;

import java.io.BufferedWriter;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Properties;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.util.ScreenShotHelper;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.client.FMLClientHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLConstructionEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import sun.gtnhprobe.Metrics;

/** Disposable client profiler with repeatable, time based camera trajectories. */
@Mod(modid = "frametimeprobe", version = "diagnostic", acceptableRemoteVersions = "*")
public final class FrameTimeProbe {
    private final Path output = Paths.get(System.getProperty("frame.probe.output"));
    private BufferedWriter frames;
    private boolean launched;
    private long previous, phaseStart, commandStamp;
    private int ticks, screenshotTicks;
    private String phase = "warmup", motion = "fixed", screenshot;
    private double x = -48, y = 12, z = -72, radius = 25, speed = 90;
    private float yaw = 0, pitch = 12;
    private boolean manual;
    private GpuTimings gpu;
    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private long frameId, frameCpuStart, frameWallStart;
    private final java.util.concurrent.ExecutorService statusIo = java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
        public Thread newThread(Runnable r) { Thread t = new Thread(r, "FrameProbe status writer"); t.setDaemon(true); return t; }
    });

    @Mod.EventHandler public void construction(FMLConstructionEvent event) throws Exception {
        if (!FMLCommonHandler.instance().getSide().isClient()) return;
        Class<?> helper = Class.forName("makamys.mclib.core.sharedstate.SharedLibHelper");
        Class.forName("makamys.mclib.core.MCLib");
        Class.forName("net.sf.cglib.proxy.NoOp");
        Field f = helper.getDeclaredField("existingLibPackages"); f.setAccessible(true);
        @SuppressWarnings("unchecked") List<String> packages = (List<String>) f.get(null);
        packages.remove("makamys.mclib"); packages.add(0, "makamys.mclib");
    }
    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) throws Exception {
        if (!FMLCommonHandler.instance().getSide().isClient()) return;
        Files.createDirectories(output);
        final Metrics.AsyncOutput frameOutput = new Metrics.AsyncOutput(output.resolve("frames.csv").toString());
        frames = new BufferedWriter(new java.io.OutputStreamWriter(frameOutput, StandardCharsets.UTF_8), 1 << 16);
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() { public void run() {
            try { frames.flush(); } catch (Exception ignored) {} frameOutput.finish();
        } }));
        frames.write("nano_time,phase,frame_ms,x,y,z,yaw,pitch,loaded_tiles,frame_id,thread_cpu_ms,width,height");
        for (String name : Metrics.NAMES) frames.write("," + name + "_count," + name + "_ms");
        for (int i = 0; i < 16; i++) frames.write(",event_" + i);
        for (String name : Metrics.NAMES) frames.write(",bg_" + name + "_count,bg_" + name + "_ms");
        frames.newLine();
        phaseStart = System.nanoTime();
        gpu = new GpuTimings(output);
        Metrics.listener = new Metrics.Listener() {
            public void enter(int id) {
                if (id == 24) {
                    frameId++; frameCpuStart = threads.getCurrentThreadCpuTime(); frameWallStart = System.nanoTime();
                    gpu.frame(frameId, phase);
                } else gpu.enter(id);
            }
            public void exit(int id) { if (id == 24) recordFrame(); else gpu.exit(id); }
        };
        FMLCommonHandler.instance().bus().register(this);
    }
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        mc.gameSettings.pauseOnLostFocus = false;
        try {
            if (!launched) {
                launched = true;
                connect();
                return;
            }
            if (++ticks % 10 == 0) command(mc);
            if (mc.theWorld == null || mc.thePlayer == null) return;
            if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) mc.displayGuiScreen(null);
            if (ticks % 100 == 0) {
                String text = "dimension=" + mc.thePlayer.dimension + "\npos=" + mc.thePlayer.posX + "," + mc.thePlayer.posY + "," + mc.thePlayer.posZ + "\nphase=" + phase + "\ntiles=" + mc.theWorld.loadedTileEntityList.size() + "\nresolution=" + mc.displayWidth + "x" + mc.displayHeight + "\nsingleplayer=" + mc.isSingleplayer();
                final byte[] statusBytes = text.getBytes(StandardCharsets.UTF_8);
                statusIo.execute(new Runnable() { public void run() { try { Files.write(output.resolve("status.txt"), statusBytes); } catch (Exception failure) { failure.printStackTrace(); } } });
                frames.flush(); gpu.flush(); Metrics.flush();
            }
        } catch (Throwable failure) { failure.printStackTrace(); }
    }
    private void command(Minecraft mc) throws Exception {
        Path file = output.resolve("command.properties");
        if (!Files.exists(file)) return;
        long stamp = Files.getLastModifiedTime(file).toMillis();
        if (stamp == commandStamp) return;
        commandStamp = stamp;
        Properties p = new Properties();
        try (java.io.Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { p.load(reader); }
        frames.flush();
        gpu.flush(); Metrics.flush();
        Files.write(output.resolve("tiles-" + phase + ".csv"), Metrics.tileSummary().getBytes(StandardCharsets.UTF_8));
        phase = p.getProperty("phase", phase).replaceAll("[^a-zA-Z0-9_-]", "_");
        motion = p.getProperty("motion", "fixed"); manual = motion.equals("manual");
        x = Double.parseDouble(p.getProperty("x", "-48")); y = Double.parseDouble(p.getProperty("y", "12")); z = Double.parseDouble(p.getProperty("z", "-72"));
        yaw = Float.parseFloat(p.getProperty("yaw", "0")); pitch = Float.parseFloat(p.getProperty("pitch", "12"));
        speed = Double.parseDouble(p.getProperty("speed", "90")); radius = Double.parseDouble(p.getProperty("radius", "25"));
        Metrics.skipTileRender = Boolean.parseBoolean(p.getProperty("skip_tiles", "false"));
        Metrics.freezeRebuild = Boolean.parseBoolean(p.getProperty("freeze_rebuild", "false"));
        Metrics.suppressGtRedraw = Boolean.parseBoolean(p.getProperty("suppress_gt_redraw", "false"));
        Metrics.enabled = Boolean.parseBoolean(p.getProperty("metrics", "true"));
        Metrics.detail = Boolean.parseBoolean(p.getProperty("detail", "true"));
        mc.gameSettings.limitFramerate = Integer.parseInt(p.getProperty("fps_limit", "260"));
        if (p.containsKey("view_distance")) mc.gameSettings.renderDistanceChunks = Integer.parseInt(p.getProperty("view_distance"));
        if (p.containsKey("width")) {
            int w = Integer.parseInt(p.getProperty("width")), h = Integer.parseInt(p.getProperty("height"));
            org.lwjgl.opengl.Display.setDisplayMode(new org.lwjgl.opengl.DisplayMode(w, h));
        }
        screenshot = p.getProperty("screenshot"); screenshotTicks = 0;
        if (Boolean.parseBoolean(p.getProperty("reconnect", "false"))) {
            connect();
        }
        if (mc.thePlayer != null && p.containsKey("chat")) mc.thePlayer.sendChatMessage(p.getProperty("chat"));
        phaseStart = System.nanoTime(); previous = 0;
        System.out.println("[FrameProbe] PHASE " + phase + " motion=" + motion);
        if (Boolean.parseBoolean(p.getProperty("shutdown", "false"))) mc.shutdown();
    }
    private void connect() {
        if (System.getProperty("frame.probe.mode", "dedicated").equals("integrated")) {
            String world = System.getProperty("frame.probe.world", "FPS-1440");
            Minecraft.getMinecraft().launchIntegratedServer(world, world, null);
            return;
        }
        FMLClientHandler.instance().setupServerList();
        FMLClientHandler.instance().connectToServer(new GuiMainMenu(), new ServerData("Frame investigation", "127.0.0.1:" + Integer.getInteger("frame.probe.port", 25581)));
    }
    @SubscribeEvent public void render(TickEvent.RenderTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) return;
        if (event.phase == TickEvent.Phase.START) {
            if (manual) return;
            double elapsed = (System.nanoTime() - phaseStart) / 1e9;
            double px = x, py = y, pz = z;
            float ry = yaw, rp = pitch;
            if (motion.equals("spin")) ry = yaw + (float) (elapsed * speed);
            if (motion.equals("sweep")) ry = yaw + (float) (90 * Math.sin(elapsed * speed / 90));
            if (motion.equals("orbit")) {
                double a = elapsed * speed * Math.PI / 180;
                px = x + radius * Math.cos(a); pz = z + radius * Math.sin(a);
                ry = (float) Math.toDegrees(Math.atan2(z - pz, x - px)) - 90;
            }
            if (motion.equals("traverse")) {
                px = x + radius * Math.sin(elapsed * speed / 90); ry = yaw + (float) (45 * Math.sin(elapsed * speed / 45));
            }
            if (motion.equals("pitch")) { ry = yaw + (float) (elapsed * speed); rp = (float) (70 * Math.sin(elapsed)); }
            mc.thePlayer.setPosition(px, py, pz);
            mc.thePlayer.prevPosX = mc.thePlayer.lastTickPosX = px;
            mc.thePlayer.prevPosY = mc.thePlayer.lastTickPosY = py;
            mc.thePlayer.prevPosZ = mc.thePlayer.lastTickPosZ = pz;
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = ry;
            mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = rp;
            mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0;
            return;
        }
        try {
            if (screenshot != null && ++screenshotTicks >= 60) {
                ScreenShotHelper.saveScreenshot(output.toFile(), screenshot + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer()); screenshot = null;
            }
        } catch (Throwable failure) { failure.printStackTrace(); }
    }
    private void recordFrame() {
        Minecraft mc = Minecraft.getMinecraft();
        long now = System.nanoTime();
        double cpuMs = (threads.getCurrentThreadCpuTime() - frameCpuStart) / 1e6;
        long[] metrics = Metrics.snapshot();
        if (mc.thePlayer == null || mc.theWorld == null) { previous = 0; return; }
        try {
            if (previous > 0) {
                StringBuilder s = new StringBuilder(650);
                s.append(now).append(',').append(phase).append(',').append((now - previous) / 1e6)
                    .append(',').append(mc.thePlayer.posX).append(',').append(mc.thePlayer.posY).append(',').append(mc.thePlayer.posZ)
                    .append(',').append(mc.thePlayer.rotationYaw).append(',').append(mc.thePlayer.rotationPitch).append(',').append(mc.theWorld.loadedTileEntityList.size())
                    .append(',').append(frameId).append(',').append(cpuMs).append(',').append(mc.displayWidth).append(',').append(mc.displayHeight);
                int n = Metrics.NAMES.length;
                for (int i = 0; i < n; i++) s.append(',').append(metrics[i * 2]).append(',').append(metrics[i * 2 + 1] / 1e6);
                for (int i = 0; i < 16; i++) s.append(',').append(metrics[n * 2 + i]);
                for (int i = 0; i < n; i++) s.append(',').append(metrics[n * 2 + 16 + i * 2]).append(',').append(metrics[n * 2 + 17 + i * 2] / 1e6);
                frames.write(s.toString()); frames.newLine();
            }
            previous = now;
        } catch (Throwable failure) { failure.printStackTrace(); }
    }
}
