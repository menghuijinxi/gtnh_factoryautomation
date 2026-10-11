package dev.gtnh.factoryautomation.gui;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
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
            for (String field : new String[] { "previous", "next", "save", "disconnect", "join", "back" })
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
            method.invoke(gui, typed, key);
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
