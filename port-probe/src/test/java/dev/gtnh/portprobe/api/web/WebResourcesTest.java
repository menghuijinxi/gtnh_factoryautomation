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
            assertEquals(0xff804020, flat.getRGB(12, 12));
            assertEquals(0xff0000ff, flat.getRGB(32, 32));
            assertEquals(0, flat.getRGB(0, 0));
            BufferedImage cube = ImageIO.read(
                new ByteArrayInputStream(
                    (byte[]) render.invoke(null, new WebResources.Sprite(path, null, null, 0xffffff, true))));
            int minX = 64, maxX = 0, minY = 64, maxY = 0;
            for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) if ((cube.getRGB(x, y) >>> 24) > 0) {
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
            assertTrue(minX > 0 && minY > 0 && maxX < 63 && maxY < 63);
            assertEquals(48, maxX - minX + 1, 1);
            assertEquals(48 * 2 / Math.sqrt(3), maxY - minY + 1, 1.5);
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
}
