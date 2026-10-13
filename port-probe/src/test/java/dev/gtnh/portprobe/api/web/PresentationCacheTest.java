package dev.gtnh.portprobe.api.web;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import dev.gtnh.webaccount.PresentationData;

public class PresentationCacheTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    static byte[] png(int color) throws Exception {
        BufferedImage image = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(20, 20, color);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    @Test
    public void sameImageReusesContentButKeepsPersonalLanguageAndStableSharedSource() throws Exception {
        Path world = temporary.getRoot()
            .toPath();
        PresentationCache cache = new PresentationCache(world, 1000000);
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        String key = PresentationData.hash(new byte[] { 1 });
        byte[] png = png(0xffff0000);
        String hash = PresentationData.hash(png);
        assertFalse(cache.enabled(first));
        cache.enabled(first, true);
        PresentationData english = new PresentationData("Iron", Arrays.asList("Metal"));
        PresentationData chinese = new PresentationData("§f铁锭", Arrays.asList("§7金属"));
        cache.put(first, key, hash, english, png, true);
        cache.put(second, key, hash, chinese, null, true);
        assertEquals("Iron", cache.shared(key).data.name);
        assertEquals("铁锭", cache.own(second, key).data.name);
        assertEquals(second, cache.shared(key, first).player);
        assertEquals(first, cache.shared(key, second).player);
        assertNotEquals(english.textHash, chinese.textHash);
        try (java.util.stream.Stream<Path> files = Files.list(world.resolve("data/singleport-presentations/images"))) {
            assertEquals(1, files.count());
        }
        long before = Files.size(world.resolve("data/singleport-presentations/index.jsonl"));
        cache.put(second, key, hash, chinese, null, true);
        assertEquals(before, Files.size(world.resolve("data/singleport-presentations/index.jsonl")));
        cache.put(first, key, hash, chinese, null, true);
        assertEquals("铁锭", cache.shared(key).data.name);
        PresentationCache loaded = new PresentationCache(world, 1000000);
        assertTrue(loaded.enabled(first));
        assertFalse(loaded.enabled(second));
        assertEquals("铁锭", loaded.shared(key).data.name);
        assertEquals(second, loaded.shared(key, first).player);
        assertArrayEquals(png, loaded.image(hash));
    }

    @Test
    public void privateItemsNeverBecomePublicAndInterruptedJournalKeepsPreviousRecords() throws Exception {
        Path world = temporary.getRoot()
            .toPath();
        PresentationCache cache = new PresentationCache(world, 1000000);
        UUID player = UUID.randomUUID();
        String key = PresentationData.hash(new byte[] { 2 });
        byte[] png = png(0xff00ff00);
        cache.put(
            player,
            key,
            PresentationData.hash(png),
            new PresentationData("Private", Arrays.asList("Description")),
            png,
            false);
        assertNull(cache.shared(key));
        Path journal = world.resolve("data/singleport-presentations/index.jsonl");
        long complete = Files.size(journal);
        Files.write(journal, "{unfinished".getBytes(StandardCharsets.UTF_8), StandardOpenOption.APPEND);
        PresentationCache loaded = new PresentationCache(world, 1000000);
        assertEquals(complete, Files.size(journal));
        assertEquals("Private", loaded.own(player, key).data.name);
        assertNull(loaded.shared(key));
    }

    @Test
    public void bulkTextPersistsWithoutImagesAndKeepsExistingPersonalAndSharedPng() throws Exception {
        Path world = temporary.getRoot()
            .toPath();
        PresentationCache cache = new PresentationCache(world, 1000000);
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        String key = PresentationData.hash(new byte[] { 91 }), another = PresentationData.hash(new byte[] { 92 });
        PresentationData chinese = new PresentationData("中文物品", Arrays.asList("客户端完整说明"));
        cache.putTexts(
            first,
            Arrays.asList(
                new PresentationCache.Text(key, chinese, true),
                new PresentationCache.Text(another, chinese, false)));
        assertEquals("", cache.own(first, key).image);
        assertNull(cache.shared(another));
        PresentationCache loaded = new PresentationCache(world, 1000000);
        assertEquals("中文物品", loaded.shared(key).data.name);
        byte[] png = png(0xff11ffff);
        String hash = PresentationData.hash(png);
        loaded.put(second, key, hash, chinese, png, true);
        assertEquals(hash, loaded.sharedImage(key, first).image);
        loaded.put(first, key, hash, chinese, null, true);
        PresentationData updated = new PresentationData("更新名称", Arrays.asList("更新描述"));
        loaded.putTexts(first, Arrays.asList(new PresentationCache.Text(key, updated, true)));
        assertEquals(hash, loaded.own(first, key).image);
        long before = Files.size(world.resolve("data/singleport-presentations/index.jsonl"));
        loaded.putTexts(first, Arrays.asList(new PresentationCache.Text(key, updated, true)));
        assertEquals(before, Files.size(world.resolve("data/singleport-presentations/index.jsonl")));
        PresentationCache restarted = new PresentationCache(world, 1000000);
        assertEquals("更新名称", restarted.own(first, key).data.name);
        assertEquals(hash, restarted.own(first, key).image);
        assertArrayEquals(png, restarted.image(hash));
        assertSame(restarted.image(hash), restarted.image(hash));
    }

    @Test
    public void rejectsInvalidPngHashSizeAndCapacityWithoutPublishingReference() throws Exception {
        Path world = temporary.getRoot()
            .toPath();
        UUID player = UUID.randomUUID();
        String key = PresentationData.hash(new byte[] { 3 });
        byte[] png = png(0xff0000ff);
        PresentationCache cache = new PresentationCache(world, png.length - 1);
        try {
            cache
                .put(player, key, PresentationData.hash(png), new PresentationData("Item", Arrays.asList()), png, true);
            fail();
        } catch (java.io.IOException expected) {
            assertEquals("presentation_cache_full", expected.getMessage());
        }
        assertNull(cache.own(player, key));
        for (byte[] invalid : new byte[][] { new byte[40], Arrays.copyOf(png, 25),
            new byte[PresentationData.MAX_PNG + 1] }) {
            try {
                PresentationCache.validatePng(invalid, PresentationData.hash(invalid));
                fail();
            } catch (java.io.IOException expected) {}
        }
        try {
            PresentationCache.validatePng(png, key);
            fail();
        } catch (java.io.IOException expected) {
            assertEquals("invalid_png", expected.getMessage());
        }
    }
}
