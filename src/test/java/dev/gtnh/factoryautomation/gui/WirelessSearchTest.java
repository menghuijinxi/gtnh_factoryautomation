package dev.gtnh.factoryautomation.gui;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.function.BiPredicate;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import dev.gtnh.factoryautomation.network.WirelessSnapshot;

public class WirelessSearchTest {

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void historyKeepsEditedQueryAcrossDevicesAndRestartUntilManuallyCleared() throws Exception {
        Field home = cpw.mods.fml.relauncher.FMLInjectionData.class.getDeclaredField("minecraftHome");
        home.setAccessible(true);
        Object previous = home.get(null);
        home.set(null, temporary.getRoot());
        try {
            Path path = temporary.getRoot()
                .toPath()
                .resolve("client.cfg");
            WirelessSearchHistory history = new WirelessSearchHistory(path.toFile());
            history.remember("bao储 ");
            assertEquals("bao储 ", history.query());
            history.save();
            WirelessSearchHistory reopened = new WirelessSearchHistory(path.toFile());
            assertEquals("bao储 ", reopened.query());
            reopened.remember("");
            reopened.save();
            assertEquals("", new WirelessSearchHistory(path.toFile()).query());
        } finally {
            home.set(null, previous);
        }
    }

    @Test
    public void absentOptionalModKeepsChineseNumbersAndCaseInsensitiveTextSearch() {
        ClassLoader absent = new ClassLoader(null) {};
        BiPredicate<String, String> matcher = WirelessNameSearch.resolve(absent);
        assertTrue(matcher.test("宝储 MAIN", "宝储"));
        assertTrue(matcher.test("宝储 MAIN", "main"));
        assertFalse(matcher.test("宝储 MAIN", "baochu"));
    }

    @Test
    public void installedNechHandlesFullPinyinInitialsMixedQueriesAndItsExistingConfiguration() throws Exception {
        String jar = System.getProperty("factoryautomation.nechTestJar");
        Assume.assumeNotNull(jar);
        try (URLClassLoader loader = new URLClassLoader(
            new URL[] { Paths.get(jar)
                .toUri()
                .toURL() },
            getClass().getClassLoader())) {
            Class<?> match = Class.forName("com.asdflj.nech.utils.Match", true, loader);
            match.getMethod("refresh")
                .invoke(null);
            BiPredicate<String, String> matcher = WirelessNameSearch.resolve(loader);
            assertTrue(matcher.test("宝储", "baochu"));
            assertTrue(matcher.test("宝储", "bc"));
            assertTrue(matcher.test("宝储", "bao储"));
            assertTrue(matcher.test("宝储", "BAOCHU"));
            assertFalse(matcher.test("宝储", "nongchang"));
            Class<?> config = Class.forName("com.asdflj.nech.NechConfig", true, loader);
            config.getField("EnableFZh2Z")
                .setBoolean(null, false);
            match.getMethod("refresh")
                .invoke(null);
            Object api = loader.loadClass("com.asdflj.nech.API")
                .getField("INSTANCE")
                .get(null);
            java.lang.reflect.Method contains = api.getClass()
                .getMethod("contains", String.class, String.class);
            assertEquals(contains.invoke(api, "主网络", "zuwangluo"), matcher.test("主网络", "zuwangluo"));
            config.getField("EnableFZh2Z")
                .setBoolean(null, true);
            match.getMethod("refresh")
                .invoke(null);
            assertEquals(contains.invoke(api, "主网络", "zuwangluo"), matcher.test("主网络", "zuwangluo"));
        }
    }

    @Test
    public void catalogKeepsCompleteListDuringBatchedRefreshAndFindsMatchesBeyondFirstPage() {
        WirelessCatalog catalog = new WirelessCatalog((name, query) -> name.contains(query));
        catalog.begin();
        WirelessSnapshot first = batch(0, 129);
        for (int i = 0; i < 128; i++) first.rows.add(row(i + 1, "矿石"));
        assertTrue(catalog.accept(first));
        assertFalse(catalog.ready());
        assertTrue(catalog.loading());
        WirelessSnapshot last = batch(1, 129);
        last.rows.add(row(129, "宝储"));
        assertTrue(catalog.accept(last));
        assertTrue(catalog.ready());
        assertFalse(catalog.loading());
        assertEquals(
            129,
            catalog.search("")
                .size());
        assertEquals(
            129,
            catalog.search("宝储")
                .get(0).number);
        assertEquals(
            129,
            catalog.search("129")
                .get(0).number);
        catalog.begin();
        assertTrue(catalog.accept(first));
        assertEquals(
            129,
            catalog.search("")
                .size());
        assertFalse(catalog.accept(batch(0, 129)));
        assertTrue(catalog.accept(batch(1, 129)));
        assertEquals(
            128,
            catalog.search("")
                .size());
    }

    private static WirelessSnapshot batch(int page, int total) {
        WirelessSnapshot snapshot = new WirelessSnapshot();
        snapshot.catalog = true;
        snapshot.page = page;
        snapshot.total = total;
        return snapshot;
    }

    private static WirelessSnapshot.Row row(int number, String name) {
        return new WirelessSnapshot.Row(number, name, Integer.toString(number), "online");
    }
}
