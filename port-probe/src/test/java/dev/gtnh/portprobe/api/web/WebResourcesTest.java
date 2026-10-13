package dev.gtnh.portprobe.api.web;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;

import org.junit.Test;

public class WebResourcesTest {

    @Test
    public void forgeLanguagePrefixesQuotedKeysAndChatArgumentsAreTranslated() throws Exception {
        WebResources.close();
        java.lang.reflect.Method language = WebResources.class
            .getDeclaredMethod("language", byte[].class, java.util.Map.class);
        language.setAccessible(true);
        java.util.Map<String, String> names = new java.util.LinkedHashMap<>();
        language.invoke(
            null,
            ("languagefile {\n S:Material.graphene=石墨烯\n S:\"gt.example.name\"=网页机器\n example.suffix=[%s]\n}")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8),
            names);
        assertEquals("石墨烯", names.get("Material.graphene"));
        assertEquals("网页机器", names.get("gt.example.name"));
        java.util.Map<String, String> indexed = (java.util.Map<String, String>) WebCatalog
            .field(WebResources.class, WebResources.class, "translations");
        indexed.putAll(names);
        assertEquals("网页机器", WebResources.name("gt.example", "English"));
        assertEquals("[14]", WebResources.chat(new net.minecraft.util.ChatComponentTranslation("example.suffix", 14)));
        assertEquals("0080ff", WebResources.hex(new byte[] { 0, (byte) 128, (byte) 255 }));
        WebResources.close();
    }

    @org.junit.Rule
    public org.junit.rules.TemporaryFolder temporary = new org.junit.rules.TemporaryFolder();

    @Test
    public void missingSyntheticContainerAndBrokenJarDoNotStopFollowingModResources() throws Exception {
        WebResources.close();
        try {
            Path root = temporary.getRoot()
                .toPath();
            Path missing = root.resolve("missing-fml-container.jar");
            Path broken = root.resolve("broken.jar");
            Files.write(broken, new byte[] { 1, 2, 3 });
            Path valid = root.resolve("valid-mod.jar");
            BufferedImage texture = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            texture.setRGB(8, 8, 0xff00ff00);
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            ImageIO.write(texture, "png", bytes);
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(valid))) {
                zip.putNextEntry(new ZipEntry("assets/example/textures/items/surviving.png"));
                zip.write(bytes.toByteArray());
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("assets/example/lang/zh_CN.lang"));
                zip.write("item.example.name=测试物品\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            long generation = ((Number) WebCatalog.field(WebResources.class, WebResources.class, "generation"))
                .longValue();
            String revision = WebResources.indexSources(java.util.Arrays.asList(missing, broken, valid), generation);
            assertTrue(revision.matches("[a-f0-9]{16}"));
            assertEquals("测试物品", WebResources.translate("item.example.name", "missing"));
            java.lang.reflect.Method png = WebResources.class.getDeclaredMethod("png", WebResources.Sprite.class);
            png.setAccessible(true);
            BufferedImage rendered = ImageIO.read(
                new ByteArrayInputStream(
                    (byte[]) png.invoke(
                        null,
                        new WebResources.Sprite(
                            "assets/example/textures/items/surviving.png",
                            null,
                            null,
                            0xffffff,
                            false))));
            assertEquals(0xff00ff00, rendered.getRGB(64, 64));
        } finally {
            WebResources.close();
        }
    }

    @Test
    public void dedicatedHeadlessJarTexturesTintOverlayAndCubeProjection() throws Exception {
        WebResources.close();
        Path jar = Files.createTempFile("web-icons-", ".jar");
        try {
            BufferedImage base = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB),
                overlay = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) base.setRGB(x, y, 0xffffffff);
            overlay.setRGB(8, 8, 0xff0000ff);
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            ImageIO.write(base, "png", bytes);
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
                zip.putNextEntry(new ZipEntry("assets/example/textures/items/base.png"));
                zip.write(bytes.toByteArray());
                zip.closeEntry();
                bytes.reset();
                ImageIO.write(overlay, "png", bytes);
                zip.putNextEntry(new ZipEntry("assets/example/textures/items/overlay.png"));
                zip.write(bytes.toByteArray());
                zip.closeEntry();
            }
            java.lang.reflect.Field gen = WebResources.class.getDeclaredField("generation");
            gen.setAccessible(true);
            java.lang.reflect.Method index = WebResources.class.getDeclaredMethod("index", Path.class, long.class);
            index.setAccessible(true);
            index.invoke(null, jar, gen.getLong(null));
            java.lang.reflect.Method render = WebResources.class.getDeclaredMethod("png", WebResources.Sprite.class);
            render.setAccessible(true);
            String path = "assets/example/textures/items/base.png";
            BufferedImage flat = ImageIO.read(
                new ByteArrayInputStream(
                    (byte[]) render.invoke(
                        null,
                        new WebResources.Sprite(
                            path,
                            null,
                            "assets/example/textures/items/overlay.png",
                            0x804020,
                            false))));
            assertEquals(0xff804020, flat.getRGB(24, 24));
            assertEquals(0xff0000ff, flat.getRGB(64, 64));
            assertEquals(0, flat.getRGB(0, 0));
            BufferedImage cube = ImageIO.read(
                new ByteArrayInputStream(
                    (byte[]) render.invoke(null, new WebResources.Sprite(path, null, null, 0xffffff, true))));
            assertEquals(128, cube.getWidth());
            int minX = 128, maxX = 0, minY = 128, maxY = 0;
            for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++) if ((cube.getRGB(x, y) >>> 24) > 0) {
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
            assertTrue(minX > 0 && minY > 0 && maxX < 127 && maxY < 127);
            assertEquals(96, maxX - minX + 1, 1);
            assertEquals(96 * 2 / Math.sqrt(3), maxY - minY + 1, 1.5);
            assertTrue("Cube silhouette must contain antialiased coverage", fractionalAlpha(cube) > 100);
            BufferedImage cable = ImageIO.read(
                new ByteArrayInputStream(
                    (byte[]) render.invoke(
                        null,
                        WebResources.Sprite.pipe(
                            new WebResources.Sprite(path, null, null, 0xff0000, true),
                            "assets/example/textures/items/overlay.png",
                            0xffffff,
                            .25))));
            // Transparent side textures deliberately isolate the end: its dimensions must both follow thickness.
            assertEquals("Only the end is red", 0xff960000, cable.getRGB(39, 76));
            BufferedImage wire = ImageIO.read(
                new ByteArrayInputStream(
                    (byte[]) render.invoke(
                        null,
                        WebResources.Sprite
                            .pipe(new WebResources.Sprite(path, null, null, 0xffffff, true), null, 0xffffff, .25))));
            int[] bounds = bounds(wire);
            assertEquals(60, bounds[2] - bounds[0] + 1, 1);
            assertTrue(
                "Wire extends horizontally instead of standing upright",
                bounds[2] - bounds[0] > bounds[3] - bounds[1]);
            assertTrue("Inventory wire rises towards the right", alphaCenterY(wire, 42) > alphaCenterY(wire, 86));
            assertTrue("Wire silhouette must contain antialiased coverage", fractionalAlpha(wire) > 100);
            // UV clipping must preserve the centered end, rather than scaling outer insulation onto the pipe.
            BufferedImage clipped = ImageIO.read(
                new ByteArrayInputStream(
                    (byte[]) render.invoke(
                        null,
                        WebResources.Sprite
                            .pipe(new WebResources.Sprite(path, null, null, 0xffffff, true), path, 0xffffff, .25))));
            assertArrayEquals(bounds, bounds(clipped));
            Path out = java.nio.file.Paths.get("build/verification");
            Files.createDirectories(out);
            ImageIO.write(
                flat,
                "png",
                out.resolve("web-item-tint.png")
                    .toFile());
            ImageIO.write(
                cube,
                "png",
                out.resolve("web-cube.png")
                    .toFile());
        } finally {
            WebResources.close();
            Files.deleteIfExists(jar);
        }
    }

    private static int fractionalAlpha(BufferedImage image) {
        int n = 0;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            int alpha = image.getRGB(x, y) >>> 24;
            if (alpha > 0 && alpha < 255) n++;
        }
        return n;
    }

    private static double alphaCenterY(BufferedImage image, int x) {
        double coverage = 0, weightedY = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            int alpha = image.getRGB(x, y) >>> 24;
            coverage += alpha;
            weightedY += alpha * y;
        }
        return weightedY / coverage;
    }

    private static int[] bounds(BufferedImage image) {
        int[] result = { image.getWidth(), image.getHeight(), 0, 0 };
        for (int y = 0; y < image.getHeight(); y++)
            for (int x = 0; x < image.getWidth(); x++) if ((image.getRGB(x, y) >>> 24) > 0) {
                result[0] = Math.min(result[0], x);
                result[1] = Math.min(result[1], y);
                result[2] = Math.max(result[2], x);
                result[3] = Math.max(result[3], y);
            }
        return result;
    }
}
