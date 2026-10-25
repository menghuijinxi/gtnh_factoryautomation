package dev.gtnh.factoryautomation.gui;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;

import org.junit.BeforeClass;
import org.junit.Test;
import org.lwjgl.input.Keyboard;

import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.network.WirelessRequest;
import dev.gtnh.factoryautomation.network.WirelessSnapshot;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Drive real text fields and GUI refresh/save handlers without opening a game or an OpenGL context. */
public class GuiWirelessNameTest {

    @BeforeClass
    public static void setup() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
    }

    @Test
    public void automaticBindingAfterSearchInitializesNumberAndNameInsteadOfSendingZero() throws Exception {
        Fixture fixture = new Fixture();
        fixture.gui.receive(fixture.snapshot("", 0, ""));
        fixture.search.setFocused(true);
        fixture.type('矿', 0);
        String id = UUID.randomUUID()
            .toString();
        fixture.gui.receive(fixture.snapshot(id, 5, "矿石处理"));
        assertEquals("5", fixture.number.getText());
        assertEquals("矿石处理", fixture.name.getText());
        fixture.name.setText("洗矿网络");
        fixture.save();
        assertEquals(WirelessRequest.RENAME, fixture.last().action);
        assertEquals(5, fixture.last().number);
        assertEquals("洗矿网络", fixture.last().name);
    }

    @Test
    public void chineseDraftSurvivesPollingAndSaveTravelsThroughUtf8ToDirectoryAndBack() throws Exception {
        Fixture fixture = new Fixture();
        UUID owner = UUID.randomUUID();
        NetworkDirectory directory = new NetworkDirectory();
        NetworkDirectory.Entry entry = directory.create(owner);
        directory.rename(entry.id, 5, "旧名称");
        fixture.gui.receive(fixture.snapshot(entry.id.toString(), 5, "旧名称"));
        fixture.name.setFocused(true);
        fixture.name.setCursorPositionEnd();
        fixture.name.setSelectionPos(0);
        for (char c : "矿石处理二号".toCharArray()) fixture.type(c, 0);
        fixture.gui.receive(fixture.snapshot(entry.id.toString(), 5, "旧名称"));
        assertEquals("矿石处理二号", fixture.name.getText());
        fixture.save();
        ByteBuf bytes = Unpooled.buffer();
        try {
            fixture.last()
                .toBytes(bytes);
            WirelessRequest request = new WirelessRequest();
            request.fromBytes(bytes);
            assertTrue(directory.rename(entry.id, request.number, request.name));
            NetworkDirectory.Entry renamed = directory.get(entry.id);
            fixture.gui.receive(fixture.snapshot(renamed.id.toString(), renamed.number, renamed.name));
            assertEquals("矿石处理二号", renamed.name);
            assertEquals("矿石处理二号", fixture.name.getText());
            assertEquals("5", fixture.number.getText());
        } finally {
            bytes.release();
        }
    }

    @Test
    public void refreshOfUntouchedFieldsShowsExternalRenameAndNumberChange() throws Exception {
        Fixture fixture = new Fixture();
        String id = UUID.randomUUID()
            .toString();
        fixture.gui.receive(fixture.snapshot(id, 5, "旧名称"));
        fixture.gui.receive(fixture.snapshot(id, 6, "共享编号新名称"));
        assertEquals("6", fixture.number.getText());
        assertEquals("共享编号新名称", fixture.name.getText());
        fixture.number.setText("");
        fixture.save();
        assertEquals(6, fixture.last().number);
    }

    @Test
    public void tabMovesFocusAndEnterSavesChineseNameUsingTheCurrentWindow() throws Exception {
        Fixture fixture = new Fixture();
        fixture.gui.inventorySlots.windowId = 17;
        fixture.gui.receive(
            fixture.snapshot(
                UUID.randomUUID()
                    .toString(),
                5,
                "旧名称"));
        fixture.search.setFocused(true);
        fixture.type('\t', Keyboard.KEY_TAB);
        assertTrue(fixture.number.isFocused());
        fixture.type('\t', Keyboard.KEY_TAB);
        assertTrue(fixture.name.isFocused());
        fixture.name.setText("主网络");
        fixture.type('\n', Keyboard.KEY_RETURN);
        assertEquals(17, fixture.last().window);
        assertEquals(WirelessRequest.RENAME, fixture.last().action);
        assertEquals("主网络", fixture.last().name);
    }

    @Test
    public void typingAndClearingSearchKeepHeaderControlsAndNameDraftVisible() throws Exception {
        Fixture fixture = new Fixture();
        String id = UUID.randomUUID()
            .toString();
        fixture.gui.receive(fixture.snapshot(id, 5, "旧名称"));
        fixture.name.setText("未保存的名字");
        fixture.search.setFocused(true);
        fixture.type('b', 0);
        WirelessSnapshot unchanged = (WirelessSnapshot) get(GuiWireless.class, fixture.gui, "snapshot");
        assertEquals(id, unchanged.network);
        assertTrue(((GuiButton) get(GuiWireless.class, fixture.gui, "save")).visible);
        assertTrue(((GuiButton) get(GuiWireless.class, fixture.gui, "save")).enabled);
        assertEquals("未保存的名字", fixture.name.getText());
        fixture.type('\b', Keyboard.KEY_BACK);
        assertEquals("", fixture.search.getText());
        assertEquals(id, ((WirelessSnapshot) get(GuiWireless.class, fixture.gui, "snapshot")).network);
    }

    @Test
    public void catalogSearchFiltersLocallyKeepsQueryAndRejectsAnotherDevicesReply() throws Exception {
        Fixture fixture = new Fixture();
        fixture.gui.receive(fixture.snapshot("current", 5, "主网络"));
        WirelessSnapshot catalog = fixture.snapshot("current", 5, "主网络");
        catalog.catalog = true;
        catalog.total = 2;
        catalog.rows.add(new WirelessSnapshot.Row(5, "宝储", "storage", "online", 1, 1, false, true, 12, 32));
        catalog.rows.add(new WirelessSnapshot.Row(6, "矿石处理", "ores", "online"));
        fixture.gui.receive(catalog);
        int requests = fixture.requests.size();
        fixture.search.setFocused(true);
        fixture.type('宝', 0);
        WirelessSnapshot view = (WirelessSnapshot) get(GuiWireless.class, fixture.gui, "snapshot");
        assertEquals(1, view.total);
        assertEquals("storage", view.rows.get(0).network);
        assertEquals(12, view.rows.get(0).usedChannels);
        assertEquals(requests, fixture.requests.size());
        WirelessSnapshot foreign = fixture.snapshot("other", 9, "另一个设备");
        foreign.window++;
        fixture.gui.receive(foreign);
        assertEquals("current", view.network);
        assertEquals("宝", fixture.search.getText());
        fixture.type('\b', Keyboard.KEY_BACK);
        assertEquals(2, view.total);
        assertEquals(requests, fixture.requests.size());
    }

    @Test
    public void repaintClearsThePreviousColorsCatalogWhileTheNewColorLoadsInBatches() throws Exception {
        Fixture fixture = new Fixture();
        WirelessSnapshot initial = fixture.snapshot("selected", 5, "当前频道");
        initial.accessPoint = false;
        initial.vacuum = true;
        initial.vacuumColor = 4;
        fixture.gui.receive(initial);
        WirelessSnapshot blue = fixture.snapshot("selected", 5, "当前频道");
        blue.accessPoint = false;
        blue.vacuum = true;
        blue.vacuumColor = 4;
        blue.catalog = true;
        blue.total = 1;
        blue.rows.add(new WirelessSnapshot.Row(6, "蓝色专用", "blue-only", "available", 0, 0, true));
        fixture.gui.receive(blue);
        set(GuiWireless.class, fixture.gui, "deleteNetwork", "blue-only");
        WirelessSnapshot red = fixture.snapshot("selected", 5, "当前频道");
        red.accessPoint = false;
        red.vacuum = true;
        red.vacuumColor = 5;
        red.catalog = true;
        red.total = 129;
        for (int i = 0; i < 128; i++) red.rows.add(new WirelessSnapshot.Row(i + 10, "红色专用", "red-" + i, "available"));
        fixture.gui.receive(red);
        WirelessSnapshot loading = (WirelessSnapshot) get(GuiWireless.class, fixture.gui, "snapshot");
        assertTrue(loading.rows.isEmpty());
        assertEquals("", get(GuiWireless.class, fixture.gui, "deleteNetwork"));
        assertEquals(1, fixture.last().page);
        WirelessSnapshot last = fixture.snapshot("selected", 5, "当前频道");
        last.accessPoint = false;
        last.vacuum = true;
        last.vacuumColor = 5;
        last.catalog = true;
        last.total = 129;
        last.page = 1;
        last.rows.add(new WirelessSnapshot.Row(138, "红色末页", "red-last", "available"));
        fixture.gui.receive(last);
        WirelessSnapshot complete = (WirelessSnapshot) get(GuiWireless.class, fixture.gui, "snapshot");
        assertEquals(129, complete.total);
        assertEquals(6, complete.rows.size());
        assertTrue(
            complete.rows.stream()
                .allMatch(row -> row.network.startsWith("red-")));
    }

    private static final class Fixture {

        final List<WirelessRequest> requests = new ArrayList<>();
        final GuiWireless gui = new GuiWireless(requests::add);
        final GuiTextField search = new GuiTextField(null, 0, 0, 276, 18);
        final GuiTextField number = new GuiTextField(null, 0, 0, 60, 18);
        final GuiTextField name = new GuiTextField(null, 0, 0, 178, 18);

        Fixture() throws Exception {
            search.setMaxStringLength(NetworkDirectory.MAX_NAME);
            name.setMaxStringLength(NetworkDirectory.MAX_NAME);
            set(GuiWireless.class, gui, "search", search);
            set(GuiWireless.class, gui, "number", number);
            set(GuiWireless.class, gui, "name", name);
            for (String field : new String[] { "previous", "next", "save", "disconnect", "join", "back", "create" })
                set(GuiWireless.class, gui, field, new GuiButton(12, 0, 0, ""));
            set(GuiScreen.class, gui, "fontRendererObj", allocate(HeadlessFont.class));
            for (String field : new String[] { "rows", "deleteRows" }) {
                Field member = GuiWireless.class.getDeclaredField(field);
                member.setAccessible(true);
                GuiButton[] buttons = (GuiButton[]) member.get(gui);
                for (int i = 0; i < buttons.length; i++) buttons[i] = new GuiButton(i, 0, 0, "");
            }
        }

        WirelessSnapshot snapshot(String network, int number, String name) {
            WirelessSnapshot snapshot = new WirelessSnapshot();
            snapshot.window = gui.inventorySlots.windowId;
            snapshot.search = search.getText();
            snapshot.accessPoint = true;
            snapshot.network = network;
            snapshot.number = number;
            snapshot.name = name;
            return snapshot;
        }

        void type(char typed, int key) throws Exception {
            Method method = GuiWireless.class.getDeclaredMethod("keyTyped", char.class, int.class);
            method.setAccessible(true);
            if (key != Keyboard.KEY_BACK) {
                method.invoke(gui, typed, key);
                return;
            }
            // Vanilla Backspace checks Ctrl; provide only an empty key-state buffer, without a native window.
            Field created = Keyboard.class.getDeclaredField("created");
            Field buffer = Keyboard.class.getDeclaredField("keyDownBuffer");
            created.setAccessible(true);
            buffer.setAccessible(true);
            Object previousCreated = created.get(null);
            ByteBuffer keys = (ByteBuffer) buffer.get(null);
            byte[] previousKeys = new byte[keys.capacity()];
            for (int i = 0; i < previousKeys.length; i++) previousKeys[i] = keys.get(i);
            try {
                created.setBoolean(null, true);
                for (int i = 0; i < previousKeys.length; i++) keys.put(i, (byte) 0);
                method.invoke(gui, typed, key);
            } finally {
                created.set(null, previousCreated);
                for (int i = 0; i < previousKeys.length; i++) keys.put(i, previousKeys[i]);
            }
        }

        void save() throws Exception {
            Field save = GuiWireless.class.getDeclaredField("save");
            save.setAccessible(true);
            Method method = GuiWireless.class.getDeclaredMethod("actionPerformed", GuiButton.class);
            method.setAccessible(true);
            method.invoke(gui, save.get(gui));
        }

        WirelessRequest last() {
            return requests.get(requests.size() - 1);
        }
    }

    private static void set(Class<?> type, Object object, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }

    private static Object get(Class<?> type, Object object, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field instance = unsafe.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(instance.get(null), type));
    }

    private static final class HeadlessFont extends FontRenderer {

        private HeadlessFont() {
            super(null, null, null, false);
        }

        @Override
        public int getStringWidth(String text) {
            return text.length() * 6;
        }

        @Override
        public String trimStringToWidth(String text, int width) {
            return text.substring(0, Math.max(0, Math.min(text.length(), width / 6)));
        }
    }
}
