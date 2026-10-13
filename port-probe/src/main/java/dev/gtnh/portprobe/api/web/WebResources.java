package dev.gtnh.portprobe.api.web;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.imageio.ImageIO;

/** Headless resource service. Descriptors contain paths and colors, never world objects. */
public final class WebResources {

    public static final class Sprite {

        public final String base;
        public final String fallback;
        public final String overlay;
        public final int color;
        public final boolean cube;
        public final int overlayColor;
        public final double thickness;

        public Sprite(String base, String fallback, String overlay, int color, boolean cube) {
            this(base, fallback, overlay, color, cube, 0xffffff, 1);
        }

        public Sprite(String base, String fallback, String overlay, int color, boolean cube, int overlayColor,
            double thickness) {
            this.base = base;
            this.fallback = fallback;
            this.overlay = overlay;
            this.color = color;
            this.cube = cube;
            this.overlayColor = overlayColor;
            this.thickness = Math.max(.125, Math.min(1, thickness));
        }

        String key() {
            return base + "|"
                + fallback
                + "|"
                + overlay
                + "|"
                + color
                + "|"
                + cube
                + "|"
                + overlayColor
                + "|"
                + thickness;
        }
    }

    private static final Map<String, Path> resources = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, String> translations = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, CompletableFuture<byte[]>> cache = Collections
        .synchronizedMap(new LinkedHashMap<String, CompletableFuture<byte[]>>(64, .75F, true));
    private static ThreadPoolExecutor io;
    private static volatile String revision = "starting";
    private static volatile boolean ready;
    private static long generation;

    private WebResources() {}

    public static synchronized void start(List<Path> sources, Path game) {
        close();
        final long capturedGeneration = generation;
        io = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<Runnable>(256), r -> {
            Thread t = new Thread(r, "SinglePortResourceIO");
            t.setDaemon(true);
            return t;
        });
        final List<Path> captured = new ArrayList<>(sources);
        io.execute(() -> {
            try {
                String indexedRevision = indexSources(captured, capturedGeneration);
                synchronized (WebResources.class) {
                    if (capturedGeneration != generation) return;
                    revision = indexedRevision;
                    ready = true;
                }
                Path gtLanguage = game.resolve("GregTech_zh_CN.lang");
                if (Files.isRegularFile(gtLanguage) && Files.size(gtLanguage) <= 10000000) {
                    Map<String, String> translated = new LinkedHashMap<>();
                    language(Files.readAllBytes(gtLanguage), translated);
                    synchronized (WebResources.class) {
                        if (capturedGeneration == generation) {
                            translations.putAll(translated);
                            revision += "-gtlang";
                        }
                    }
                }
                // GTNH also supplies translations as loose TX Loader files, outside mod JARs.
                Path txLanguages = game.resolve("config/txloader/load");
                if (Files.isDirectory(txLanguages)) {
                    Map<String, String> translated = new LinkedHashMap<>();
                    try (java.util.stream.Stream<Path> paths = Files.walk(txLanguages)) {
                        java.util.Iterator<Path> files = paths.filter(p -> p.endsWith("zh_CN.lang"))
                            .limit(5000)
                            .iterator();
                        while (files.hasNext()) {
                            Path file = files.next();
                            if (Files.isRegularFile(file) && Files.size(file) <= 4000000)
                                language(Files.readAllBytes(file), translated);
                        }
                    }
                    synchronized (WebResources.class) {
                        if (capturedGeneration == generation) {
                            translations.putAll(translated);
                            revision += "-txlang";
                        }
                    }
                }
                // The dedicated vanilla server has no textures. Cache the verified official client as resources only.
                Path vanilla = game.resolve("config/singleport-web-cache/minecraft-1.7.10.jar");
                if (!Files.isRegularFile(vanilla) || Files.size(vanilla) != 5256245
                    || !hex(
                        MessageDigest.getInstance("SHA-1")
                            .digest(Files.readAllBytes(vanilla))).equals("e80d9b3bf5085002218d4be59e668bac718abbc6"))
                    downloadVanilla(vanilla);
                index(vanilla, capturedGeneration);
                synchronized (WebResources.class) {
                    if (capturedGeneration == generation) revision += "-vanilla";
                }
            } catch (Exception error) {
                synchronized (WebResources.class) {
                    if (capturedGeneration != generation) return;
                    ready = true;
                }
                dev.gtnh.portprobe.ProbeSettings.LOG.warn(
                    "Optional web resource initialization incomplete; indexed mod resources remain available",
                    error);
            }
        });
    }

    public static boolean ready() {
        return ready;
    }

    public static String revision() {
        return revision;
    }

    public static boolean contains(String path) {
        return path != null && resources.containsKey(path);
    }

    /** Match only a unique resource; ambiguous names never silently pick another mod's texture. */
    public static String uniqueTexture(String suffix) {
        String found = null;
        for (String path : resources.keySet()) if (path.endsWith(suffix)) {
            if (found != null) return null;
            found = path;
        }
        return found;
    }

    public static String translate(String key, String fallback) {
        return translations.getOrDefault(key, fallback);
    }

    public static String name(String key, String fallback) {
        String translated = translate(key, null);
        return translated == null ? translate(key + ".name", fallback) : translated;
    }

    /** Translate chat suffixes using indexed resources without changing the server's global language. */
    public static String chat(net.minecraft.util.IChatComponent component) {
        if (component == null) return "";
        String text;
        if (component instanceof net.minecraft.util.ChatComponentTranslation) {
            net.minecraft.util.ChatComponentTranslation translation = (net.minecraft.util.ChatComponentTranslation) component;
            Object[] args = translation.getFormatArgs()
                .clone();
            for (int i = 0; i < args.length; i++) if (args[i] instanceof net.minecraft.util.IChatComponent)
                args[i] = chat((net.minecraft.util.IChatComponent) args[i]);
            try {
                text = String.format(java.util.Locale.ROOT, name(translation.getKey(), translation.getKey()), args);
            } catch (java.util.IllegalFormatException invalid) {
                text = translation.getUnformattedTextForChat();
            }
        } else text = component.getUnformattedTextForChat();
        StringBuilder out = new StringBuilder(text);
        for (net.minecraft.util.IChatComponent sibling : component.getSiblings()) out.append(chat(sibling));
        return out.toString();
    }

    static String indexSources(List<Path> sources, long capturedGeneration) throws Exception {
        // 1.7.10 stores vanilla translations in the asset index, not in its client JAR.
        // Ship the verified official zh_CN asset (SHA-1 eb206c38395f02f84e1062af3fab9e05cb15611f) for offline servers.
        for (String filename : new String[] { "minecraft-1.7.10-zh_CN.lang", "gtnh-2.9.0-rc1-zh_CN.lang" }) {
            try (InputStream fallback = WebResources.class.getResourceAsStream("/webcatalog/" + filename)) {
                if (fallback != null) {
                    Map<String, String> names = new LinkedHashMap<>();
                    language(read(fallback, 4000000), names);
                    synchronized (WebResources.class) {
                        if (capturedGeneration == generation) translations.putAll(names);
                    }
                }
            }
        }
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (Path source : new java.util.LinkedHashSet<>(sources)) {
            synchronized (WebResources.class) {
                if (capturedGeneration != generation) return "starting";
            }
            try {
                // FML's synthetic containers can name paths that do not exist on a dedicated server.
                if (!Files.isRegularFile(source) && !Files.isDirectory(source))
                    throw new java.nio.file.NoSuchFileException(source.toString());
                index(source, capturedGeneration);
                digest.update(
                    (source.toString() + Files.getLastModifiedTime(source)
                        + (Files.isRegularFile(source) ? Files.size(source) : 0)).getBytes(StandardCharsets.UTF_8));
            } catch (Exception unavailable) {
                dev.gtnh.portprobe.ProbeSettings.LOG.warn(
                    "Skipping unavailable web resource source {} ({})",
                    source,
                    unavailable.getClass()
                        .getSimpleName());
            }
        }
        return hex(digest.digest()).substring(0, 16);
    }

    private static void index(Path source, long capturedGeneration) throws Exception {
        Map<String, Path> indexed = new LinkedHashMap<>();
        Map<String, String> language = new LinkedHashMap<>();
        if (Files.isDirectory(source)) {
            Path assets = source.resolve("assets");
            if (!Files.isDirectory(assets)) return;
            try (java.util.stream.Stream<Path> paths = Files.walk(assets)) {
                paths.filter(Files::isRegularFile)
                    .forEach(p -> {
                        String key = source.relativize(p)
                            .toString()
                            .replace('\\', '/');
                        if (allowed(key)) indexed.put(key, source);
                        if (key.endsWith("/lang/zh_CN.lang")) try {
                            if (Files.size(p) <= 4000000) language(Files.readAllBytes(p), language);
                        } catch (Exception ignored) {}
                    });
            }
        } else if (Files.isRegularFile(source)) {
            try (ZipFile zip = new ZipFile(source.toFile())) {
                java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry e = entries.nextElement();
                    if (allowed(e.getName())) indexed.put(e.getName(), source);
                    if (e.getName()
                        .endsWith("/lang/zh_CN.lang") && e.getSize() < 4000000) {
                        try (InputStream input = zip.getInputStream(e)) {
                            language(read(input, 4000000), language);
                        }
                    }
                }
            }
        }
        synchronized (WebResources.class) {
            if (capturedGeneration == generation) {
                resources.putAll(indexed);
                translations.putAll(language);
            }
        }
    }

    private static boolean allowed(String path) {
        return path.matches("assets/[a-z0-9_.-]+/textures/[A-Za-z0-9_./-]+\\.png") && !path.contains("..");
    }

    private static void language(byte[] bytes, Map<String, String> target) {
        for (String line : new String(bytes, StandardCharsets.UTF_8).split("\\r?\\n")) {
            int eq = line.indexOf('=');
            if (eq > 0 && !line.trim()
                .startsWith("#")) {
                String key = line.substring(0, eq)
                    .trim();
                // GregTech_zh_CN.lang is a Forge configuration, with S: prefixes and quoted keys.
                if (key.startsWith("S:")) key = key.substring(2);
                if (key.startsWith("\"") && key.endsWith("\"")) key = key.substring(1, key.length() - 1);
                target.put(key, line.substring(eq + 1));
            }
        }
    }

    private static void downloadVanilla(Path target) throws Exception {
        String metadata = new String(
            fetch(
                "https://piston-meta.mojang.com/v1/packages/ed5d8789ed29872ea2ef1c348302b0c55e3f3468/1.7.10.json",
                200000),
            StandardCharsets.UTF_8);
        com.google.gson.JsonObject client = new com.google.gson.JsonParser().parse(metadata)
            .getAsJsonObject()
            .getAsJsonObject("downloads")
            .getAsJsonObject("client");
        String url = client.get("url")
            .getAsString();
        if (!url.startsWith("https://launcher.mojang.com/") && !url.startsWith("https://piston-data.mojang.com/"))
            throw new IllegalArgumentException("invalid_resource_url");
        byte[] data = fetch(url, 20000000);
        if (!hex(
            MessageDigest.getInstance("SHA-1")
                .digest(data)).equals(
                    client.get("sha1")
                        .getAsString()))
            throw new IllegalArgumentException("resource_hash_mismatch");
        Files.createDirectories(target.getParent());
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(temp, data);
        Files.move(temp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static byte[] fetch(String url, int max) throws Exception {
        java.net.URLConnection connection = new java.net.URL(url).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        try (InputStream input = connection.getInputStream()) {
            return read(input, max);
        }
    }

    private static byte[] read(InputStream input, int max) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = input.read(buffer)) >= 0;) {
            if (output.size() + n > max) throw new IllegalArgumentException("resource_too_large");
            output.write(buffer, 0, n);
        }
        return output.toByteArray();
    }

    public static String hex(byte[] bytes) {
        char[] alphabet = "0123456789abcdef".toCharArray(), result = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            result[i * 2] = alphabet[(bytes[i] >>> 4) & 15];
            result[i * 2 + 1] = alphabet[bytes[i] & 15];
        }
        return new String(result);
    }

    private static BufferedImage load(String path) throws Exception {
        if (path == null || path.isEmpty()) return null;
        Path source = resources.get(path);
        if (source == null) return null;
        byte[] bytes;
        if (Files.isDirectory(source)) {
            if (Files.size(source.resolve(path)) > 4000000) return null;
            bytes = Files.readAllBytes(source.resolve(path));
        } else try (ZipFile zip = new ZipFile(source.toFile());
            InputStream input = zip.getInputStream(zip.getEntry(path))) {
                bytes = read(input, 4000000);
            }
        try (javax.imageio.stream.ImageInputStream input = ImageIO
            .createImageInputStream(new ByteArrayInputStream(bytes))) {
            java.util.Iterator<javax.imageio.ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return null;
            javax.imageio.ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                if (reader.getWidth(0) > 4096 || reader.getHeight(0) > 4096) return null;
                BufferedImage image = reader.read(0);
                return image.getHeight() > image.getWidth()
                    ? image.getSubimage(0, 0, image.getWidth(), image.getWidth())
                    : image;
            } finally {
                reader.dispose();
            }
        }
    }

    public static CompletableFuture<byte[]> render(Sprite sprite) {
        String key = revision + (sprite == null ? "missing" : sprite.key());
        synchronized (cache) {
            CompletableFuture<byte[]> found = cache.get(key);
            if (found != null) return found;
            if (cache.size() >= 2048) cache.remove(
                cache.keySet()
                    .iterator()
                    .next());
            CompletableFuture<byte[]> result = new CompletableFuture<>();
            cache.put(key, result);
            try {
                if (io == null) result.complete(png(null));
                else io.execute(() -> {
                    try {
                        result.complete(png(sprite));
                    } catch (Exception error) {
                        try {
                            result.complete(png(null));
                        } catch (Exception failure) {
                            result.completeExceptionally(failure);
                        }
                    }
                });
            } catch (Exception busy) {
                cache.remove(key);
                result.completeExceptionally(new WebFailure(429, "web_busy"));
            }
            return result;
        }
    }

    private static BufferedImage tint(BufferedImage source, int color) {
        BufferedImage out = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < source.getHeight(); y++) for (int x = 0; x < source.getWidth(); x++) {
            int p = source.getRGB(x, y);
            out.setRGB(
                x,
                y,
                (p & 0xff000000) | (((p >> 16 & 255) * (color >> 16 & 255) / 255) << 16)
                    | (((p >> 8 & 255) * (color >> 8 & 255) / 255) << 8)
                    | ((p & 255) * (color & 255) / 255));
        }
        return out;
    }

    private static byte[] png(Sprite sprite) throws Exception {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        BufferedImage base = sprite == null ? null : load(sprite.base);
        if (base == null && sprite != null) base = load(sprite.fallback);
        if (base == null) {
            g.setColor(new java.awt.Color(192, 204, 213));
            g.fillRoundRect(8, 8, 48, 48, 8, 8);
            g.setColor(new java.awt.Color(90, 114, 126));
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 36));
            g.drawString("?", 22, 45);
        } else {
            base = tint(base, sprite.color);
            BufferedImage overlay = load(sprite.overlay);
            if (overlay != null) {
                Graphics2D layers = base.createGraphics();
                layers.setComposite(AlphaComposite.SrcOver);
                layers.drawImage(tint(overlay, sprite.overlayColor), 0, 0, base.getWidth(), base.getHeight(), null);
                layers.dispose();
            }
            if (sprite.cube) {
                // Equal projected edge lengths; fit the entire cube inside the transparent canvas.
                double d = 48.0 / Math.sqrt(3), w = sprite.thickness, top = (64 - d * (1 + w)) / 2,
                    s = 24.0 * w / base.getWidth(), v = d * w / 2 / base.getWidth(), h = d / base.getWidth();
                g.drawImage(base, new AffineTransform(s, v, -s, v, 32, top), null);
                g.drawImage(tint(base, 0xbebebe), new AffineTransform(s, v, 0, h, 32 - 24 * w, top + d * w / 2), null);
                g.drawImage(tint(base, 0x969696), new AffineTransform(s, -v, 0, h, 32, top + d * w), null);
            } else g.drawImage(base, 8, 8, 48, 48, null);
        }
        g.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    public static synchronized void close() {
        generation++;
        if (io != null) io.shutdownNow();
        io = null;
        ready = false;
        synchronized (cache) {
            for (CompletableFuture<byte[]> future : cache.values())
                future.completeExceptionally(new WebFailure(503, "resource_closed"));
        }
        resources.clear();
        translations.clear();
        cache.clear();
    }
}
