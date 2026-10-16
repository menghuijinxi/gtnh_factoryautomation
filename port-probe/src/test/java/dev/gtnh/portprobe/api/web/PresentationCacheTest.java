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

    @Test
    public void nativeGroupMetadataSurvivesDiskReloadAndKeepsPersonalSourcesSeparate() throws Exception {
        Path game = temporary.getRoot()
            .toPath();
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        String key = PresentationData.hash(new byte[] { 21 });
        String firstGroup = PresentationData.hash(new byte[] { 22 }),
            secondGroup = PresentationData.hash(new byte[] { 23 });
        PresentationCache cache = new PresentationCache(game, 1000000);
        cache.putTexts(
            first,
            Arrays.asList(
                new PresentationCache.Text(
                    key,
                    new PresentationData("Gas", Arrays.asList(), firstGroup, "Fluids"),
                    true)));
        cache.putTexts(
            second,
            Arrays.asList(
                new PresentationCache.Text(
                    key,
                    new PresentationData("\u6c14\u4f53", Arrays.asList(), secondGroup, "\u6d41\u4f53"),
                    true)));
        PresentationCache restored = new PresentationCache(game, 1000000);
        assertEquals(firstGroup, restored.own(first, key).data.groupId);
        assertEquals(secondGroup, restored.own(second, key).data.groupId);
        assertEquals(firstGroup, restored.shared(key, second).data.groupId);
        assertEquals(secondGroup, restored.shared(key, first).data.groupId);
    }

    static byte[] png(int color) throws Exception {
        BufferedImage image = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(20, 20, color);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    @Test
    public void sameImageReusesContentButKeepsPersonalLanguageAndStableSharedSource() throws Exception {
        Path game = temporary.getRoot()
            .toPath();
        PresentationCache cache = new PresentationCache(game, 1000000);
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
        try (java.util.stream.Stream<Path> files = Files.list(game.resolve("cache/singleport-presentations/images"))) {
            assertEquals(1, files.count());
        }
        long before = Files.size(game.resolve("cache/singleport-presentations/index.jsonl"));
        cache.put(second, key, hash, chinese, null, true);
        assertEquals(before, Files.size(game.resolve("cache/singleport-presentations/index.jsonl")));
        cache.put(first, key, hash, chinese, null, true);
        assertEquals("铁锭", cache.shared(key).data.name);
        PresentationCache loaded = new PresentationCache(game, 1000000);
        assertTrue(loaded.enabled(first));
        assertFalse(loaded.enabled(second));
        assertEquals("铁锭", loaded.shared(key).data.name);
        assertEquals(second, loaded.shared(key, first).player);
        assertArrayEquals(png, loaded.image(hash));
    }

    @Test
    public void privateItemsNeverBecomePublicAndInterruptedJournalKeepsPreviousRecords() throws Exception {
        Path game = temporary.getRoot()
            .toPath();
        PresentationCache cache = new PresentationCache(game, 1000000);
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
        Path journal = game.resolve("cache/singleport-presentations/index.jsonl");
        long complete = Files.size(journal);
        Files.write(journal, "{unfinished".getBytes(StandardCharsets.UTF_8), StandardOpenOption.APPEND);
        PresentationCache loaded = new PresentationCache(game, 1000000);
        assertEquals(complete, Files.size(journal));
        assertEquals("Private", loaded.own(player, key).data.name);
        assertNull(loaded.shared(key));
    }

    @Test
    public void bulkTextPersistsWithoutImagesAndKeepsExistingPersonalAndSharedPng() throws Exception {
        Path game = temporary.getRoot()
            .toPath();
        PresentationCache cache = new PresentationCache(game, 1000000);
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
        PresentationCache loaded = new PresentationCache(game, 1000000);
        assertEquals("中文物品", loaded.shared(key).data.name);
        byte[] png = png(0xff11ffff);
        String hash = PresentationData.hash(png);
        loaded.put(second, key, hash, chinese, png, true);
        assertEquals(hash, loaded.sharedImage(key, first).image);
        loaded.put(first, key, hash, chinese, null, true);
        PresentationData updated = new PresentationData("更新名称", Arrays.asList("更新描述"));
        loaded.putTexts(first, Arrays.asList(new PresentationCache.Text(key, updated, true)));
        assertEquals(hash, loaded.own(first, key).image);
        long before = Files.size(game.resolve("cache/singleport-presentations/index.jsonl"));
        loaded.putTexts(first, Arrays.asList(new PresentationCache.Text(key, updated, true)));
        assertEquals(before, Files.size(game.resolve("cache/singleport-presentations/index.jsonl")));
        PresentationCache restarted = new PresentationCache(game, 1000000);
        assertEquals("更新名称", restarted.own(first, key).data.name);
        assertEquals(hash, restarted.own(first, key).image);
        assertArrayEquals(png, restarted.image(hash));
        assertSame(restarted.image(hash), restarted.image(hash));
    }

    @Test
    public void existingFullJournalStillAcceptsIconsTextAndOptOut() throws Exception {
        Path game = temporary.getRoot()
            .toPath();
        PresentationCache cache = new PresentationCache(game, 1000000);
        UUID player = UUID.randomUUID();
        cache.enabled(player, true);
        String key = PresentationData.hash(new byte[] { 81 });
        byte[] png = png(0xff113344);
        Path journal = game.resolve("cache/singleport-presentations/index.jsonl");
        byte[] original = Files.readAllBytes(journal), record = Arrays.copyOf(original, 4096);
        Arrays.fill(record, original.length - 1, record.length - 1, (byte) ' ');
        record[record.length - 1] = '\n';
        try (java.io.OutputStream output = Files.newOutputStream(journal, StandardOpenOption.APPEND)) {
            byte[] block = new byte[record.length * 1024];
            for (int i = 0; i < 1024; i++) System.arraycopy(record, 0, block, i * record.length, record.length);
            while (Files.size(journal) <= 67108864) output.write(block);
        }
        cache = new PresentationCache(game, 1000000);
        cache.put(player, key, PresentationData.hash(png), new PresentationData("旧名称", Arrays.asList()), png, true);
        cache.putTexts(
            player,
            Arrays.asList(
                new PresentationCache.Text(key, new PresentationData("更新名称", Arrays.asList("机器类型：电路装配线")), true)));
        cache.enabled(player, false);
        assertTrue(Files.size(journal) < 10000);
        PresentationCache loaded = new PresentationCache(game, 1000000);
        assertFalse(loaded.enabled(player));
        assertEquals("更新名称", loaded.own(player, key).data.name);
        assertArrayEquals(png, loaded.image(PresentationData.hash(png)));
    }

    @Test
    public void fullImageCacheReclaimsOldImagesKeepsNamesAndAcceptsReupload() throws Exception {
        Path game = temporary.getRoot()
            .toPath();
        byte[] first = png(0xff112244), second = png(0xff556688), third = png(0xff99aacc);
        long capacity = Math.max(first.length, Math.max(second.length, third.length)) * 2L;
        PresentationCache cache = new PresentationCache(game, capacity);
        UUID player = UUID.randomUUID();
        String a = PresentationData.hash(new byte[] { 71 }), b = PresentationData.hash(new byte[] { 72 }),
            c = PresentationData.hash(new byte[] { 73 });
        String ah = PresentationData.hash(first), bh = PresentationData.hash(second), ch = PresentationData.hash(third);
        PresentationData data = new PresentationData("保留中文名", Arrays.asList("保留机器类型描述"));
        cache.put(player, a, ah, data, first, true);
        cache.put(player, b, bh, data, second, true);
        cache.image(ah); // Reading an image makes it more recent than an unused upload.
        cache.put(player, c, ch, data, third, false);
        assertTrue(cache.hasImage(ah));
        assertFalse(cache.hasImage(bh));
        assertEquals("", cache.own(player, b).image);
        assertEquals("保留中文名", cache.own(player, b).data.name);
        assertNull(cache.sharedImage(b, null));
        assertNull(cache.shared(c));
        cache.enabled(player, false);
        PresentationCache loaded = new PresentationCache(game, capacity);
        assertEquals("保留中文名", loaded.own(player, b).data.name);
        assertEquals("", loaded.own(player, b).image);
        loaded.put(player, b, bh, data, second, true);
        assertEquals(bh, loaded.sharedImage(b, null).image);
        assertArrayEquals(second, loaded.image(bh));
        assertFalse(loaded.enabled(player));
        try (java.util.stream.Stream<Path> files = Files.list(game.resolve("cache/singleport-presentations/images"))) {
            assertTrue(files.mapToLong(file -> {
                try {
                    return Files.size(file);
                } catch (java.io.IOException failure) {
                    throw new AssertionError(failure);
                }
            })
                .sum() <= capacity);
        }
    }

    @Test
    public void compactionPreservesAllCurrentSourcesPrivateTextAndLargeCatalogs() throws Exception {
        Path game = temporary.getRoot()
            .toPath();
        PresentationCache cache = new PresentationCache(game, 1000000, 100);
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        String key = PresentationData.hash(new byte[] { 61 }), privateKey = PresentationData.hash(new byte[] { 62 });
        PresentationData original = new PresentationData("原来源", Arrays.asList("原描述"));
        PresentationData translated = new PresentationData("第二来源", Arrays.asList("第二描述"));
        cache.enabled(first, true);
        cache.putTexts(
            first,
            Arrays.asList(
                new PresentationCache.Text(key, original, true),
                new PresentationCache.Text(privateKey, original, false)));
        cache.putTexts(second, Arrays.asList(new PresentationCache.Text(key, translated, true)));
        // A legitimate live catalog is allowed to exceed the compaction threshold.
        assertTrue(Files.size(game.resolve("cache/singleport-presentations/index.jsonl")) > 100);
        cache.putTexts(first, Arrays.asList(new PresentationCache.Text(key, translated, true)));
        cache.enabled(first, false);
        Files.write(game.resolve("cache/singleport-presentations/index.jsonl.tmp"), new byte[] { '{' });
        PresentationCache loaded = new PresentationCache(game, 1000000, 100);
        assertFalse(loaded.enabled(first));
        assertEquals(first, loaded.shared(key).player);
        assertEquals(second, loaded.shared(key, first).player);
        assertEquals("第二来源", loaded.own(first, key).data.name);
        assertEquals("原来源", loaded.own(first, privateKey).data.name);
        assertNull(loaded.shared(privateKey));
        assertEquals(
            3,
            Files.readAllLines(game.resolve("cache/singleport-presentations/index.jsonl"), StandardCharsets.UTF_8)
                .stream()
                .filter(line -> line.contains("\"key\""))
                .count());
    }

    @Test
    public void rejectsInvalidPngHashSizeAndCapacityWithoutPublishingReference() throws Exception {
        Path game = temporary.getRoot()
            .toPath();
        UUID player = UUID.randomUUID();
        String key = PresentationData.hash(new byte[] { 3 });
        byte[] png = png(0xff0000ff);
        PresentationCache cache = new PresentationCache(game, png.length - 1);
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
