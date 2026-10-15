package dev.gtnh.factoryautomation.gui;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.URI;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.network.WebAccountNetwork;
import dev.gtnh.webaccount.AccountCrypto;
import dev.gtnh.webaccount.WebAddress;

@SideOnly(Side.CLIENT)
public final class GuiWebAccount extends GuiScreen {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final ThreadPoolExecutor CRYPTO = new ThreadPoolExecutor(
        1,
        1,
        0,
        TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(1),
        runnable -> {
            Thread thread = new Thread(runnable, "FactoryWebAccountCrypto");
            thread.setDaemon(true);
            return thread;
        });
    private final GuiScreen previous;
    private GuiTextField username;
    private PasswordField password;
    private PasswordField confirmation;
    private GuiButton save;
    private GuiButton website;
    private GuiButton presentation;
    private JsonObject info;
    private boolean registered;
    private boolean waiting;
    private boolean saved;
    private volatile boolean closed;
    private volatile Calculation computed;
    private int sequence;
    private int ticks;
    private int left;
    private int top;
    private String status = "";
    private String websiteUrl = "";

    private static final class Calculation {

        final int sequence;
        final String payload;
        final String error;

        Calculation(int sequence, String payload, String error) {
            this.sequence = sequence;
            this.payload = payload;
            this.error = error;
        }
    }

    public GuiWebAccount(GuiScreen previous) {
        this.previous = previous;
    }

    private static String text(String key) {
        return StatCollector.translateToLocal("factoryautomation.webaccount." + key);
    }

    @Override
    public void initGui() {
        left = (width - 320) / 2;
        top = Math.max(3, (height - 240) / 2);
        Keyboard.enableRepeatEvents(true);
        buttonList.clear();
        username = new GuiTextField(fontRendererObj, left + 10, top + 38, 300, 18);
        username.setMaxStringLength(32);
        username.setText(
            info != null && registered ? info.get("username")
                .getAsString() : "");
        password = new PasswordField(left + 10, top + 68);
        confirmation = new PasswordField(left + 10, top + 98);
        save = new GuiButton(0, left + 10, top + 125, 145, 20, text(registered ? "change" : "register"));
        website = new GuiButton(1, left + 165, top + 125, 145, 20, text("website"));
        buttonList.add(save);
        buttonList.add(website);
        buttonList.add(new GuiButton(2, left + 10, top + 150, 145, 20, text("refresh")));
        buttonList.add(new GuiButton(3, left + 165, top + 150, 145, 20, text("back")));
        presentation = new GuiButton(4, left + 10, top + 175, 300, 20, text("presentation.off"));
        buttonList.add(presentation);
        updateButtons();
        if (info == null && !waiting) refresh();
    }

    private void refresh() {
        clearPasswords();
        info = null;
        sequence = SEQUENCE.incrementAndGet();
        waiting = true;
        ticks = 0;
        status = text("loading");
        JsonObject input = new JsonObject();
        input.addProperty("action", "info");
        WebAccountNetwork.request(sequence, input.toString());
        updateButtons();
    }

    public void receive(WebAccountNetwork.Packet packet) {
        if (packet.sequence != sequence || closed) return;
        waiting = false;
        try {
            JsonObject result = new JsonParser().parse(packet.payload)
                .getAsJsonObject();
            if (result.has("error")) {
                status = text(
                    "error." + result.get("error")
                        .getAsString());
                info = null;
            } else if (result.has("ok")) {
                saved = true;
                registered = true;
                refresh();
                return;
            } else {
                if (!AccountCrypto.PROTOCOL.equals(
                    result.get("protocol")
                        .getAsString())
                    || result.get("iterations")
                        .getAsInt() != AccountCrypto.ACCOUNT_ITERATIONS
                    || result.get("worldIterations")
                        .getAsInt() != AccountCrypto.WORLD_ITERATIONS)
                    throw new IllegalArgumentException();
                AccountCrypto.decode(
                    result.get("worldSalt")
                        .getAsString());
                AccountCrypto.decode(
                    result.get("salt")
                        .getAsString());
                info = result;
                ServerData server = mc.func_147104_D();
                SocketAddress peer = mc.getNetHandler() == null ? null
                    : mc.getNetHandler()
                        .getNetworkManager()
                        .getSocketAddress();
                websiteUrl = WebAddress.gameOrigin(
                    server == null ? "" : server.serverIP,
                    peer instanceof InetSocketAddress ? (InetSocketAddress) peer : null,
                    result.get("origin")
                        .getAsString());
                registered = result.get("registered")
                    .getAsBoolean();
                username.setText(
                    registered ? result.get("username")
                        .getAsString() : "");
                status = text(saved ? "saved" : registered ? "bound" : "new_account");
                saved = false;
            }
        } catch (RuntimeException error) {
            info = null;
            status = text("error.invalid_response");
        }
        clearPasswords();
        updateButtons();
    }

    private void updateButtons() {
        if (save == null) return;
        save.displayString = text(registered ? "change" : "register");
        save.enabled = info != null && !waiting;
        website.enabled = info != null && !waiting && !websiteUrl.isEmpty();
        username.setEnabled(!registered && !waiting);
        password.setEnabled(!waiting);
        confirmation.setEnabled(!waiting);
        ((GuiButton) buttonList.get(2)).enabled = !waiting;
    }

    private void clearPasswords() {
        if (password != null) password.setText("");
        if (confirmation != null) confirmation.setText("");
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 4) {
            dev.gtnh.factoryautomation.client.WebPresentationClient.toggle();
            return;
        }
        if (button.id == 3) {
            mc.displayGuiScreen(previous);
            return;
        }
        if (button.id == 2) {
            refresh();
            return;
        }
        if (button.id == 1) {
            try {
                URI uri = URI.create(websiteUrl);
                java.awt.Desktop.getDesktop()
                    .browse(uri);
            } catch (Exception error) {
                status = websiteUrl;
            }
            return;
        }
        if (button.id != 0 || info == null || waiting) return;
        if (!password.getText()
            .equals(confirmation.getText())) {
            status = text("error.password_mismatch");
            return;
        }
        String name;
        try {
            name = AccountCrypto.username(username.getText());
        } catch (IllegalArgumentException error) {
            status = text("error.invalid_username");
            return;
        }
        final String accountName = name;
        final JsonObject challenge = info;
        final char[] secret = password.getText()
            .toCharArray();
        final int calculationSequence = sequence;
        clearPasswords();
        waiting = true;
        ticks = 0;
        status = text("calculating");
        updateButtons();
        try {
            CRYPTO.execute(() -> {
                AccountCrypto.Keys keys = null;
                try {
                    String salt = challenge.get("salt")
                        .getAsString();
                    String worldSalt = challenge.get("worldSalt")
                        .getAsString();
                    keys = AccountCrypto.keys(secret, worldSalt, salt, AccountCrypto.ACCOUNT_ITERATIONS);
                    JsonObject input = new JsonObject();
                    input.addProperty("action", "save");
                    input.addProperty(
                        "request",
                        challenge.get("request")
                            .getAsString());
                    input.addProperty("username", accountName);
                    input.addProperty("salt", salt);
                    input.addProperty("storedKey", AccountCrypto.base64(keys.storedKey));
                    input.addProperty("serverKey", AccountCrypto.base64(keys.serverKey));
                    if (!closed) computed = new Calculation(calculationSequence, input.toString(), null);
                } catch (Exception error) {
                    if (!closed) computed = new Calculation(
                        calculationSequence,
                        null,
                        error instanceof IllegalArgumentException ? error.getMessage() : "calculation_failed");
                } finally {
                    Arrays.fill(secret, '\0');
                    if (keys != null) keys.clear();
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException error) {
            Arrays.fill(secret, '\0');
            waiting = false;
            status = text("error.login_busy");
            updateButtons();
        }
    }

    @Override
    public void updateScreen() {
        presentation.enabled = dev.gtnh.factoryautomation.client.WebPresentationClient.known()
            && !dev.gtnh.factoryautomation.client.WebPresentationClient.busy();
        presentation.displayString = text(
            "presentation." + (dev.gtnh.factoryautomation.client.WebPresentationClient.enabled() ? "on" : "off"))
            + (dev.gtnh.factoryautomation.client.WebPresentationClient.known()
                && dev.gtnh.factoryautomation.client.WebPresentationClient.busy() ? "..." : "");
        username.updateCursorCounter();
        password.updateCursorCounter();
        confirmation.updateCursorCounter();
        Calculation result = computed;
        if (result != null) {
            computed = null;
            if (result.sequence == sequence && waiting) {
                if (result.error == null) {
                    WebAccountNetwork.request(sequence, result.payload);
                    status = text("saving");
                    ticks = 0;
                } else {
                    waiting = false;
                    status = text("error." + result.error);
                    updateButtons();
                }
            }
        }
        if (waiting && ++ticks > 1200) {
            waiting = false;
            info = null;
            sequence = SEQUENCE.incrementAndGet();
            status = text("error.request_expired");
            updateButtons();
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawRect(left, top, left + 320, top + 238, 0xE0182635);
        drawCenteredString(fontRendererObj, text("title"), width / 2, top + 10, 0xFFFFFF);
        String[] labels = { "username", "password", "confirm" };
        for (int i = 0; i < labels.length; i++)
            drawString(fontRendererObj, text(labels[i]), left + 10, top + 27 + i * 30, 0xC8D8E8);
        username.drawTextBox();
        password.drawTextBox();
        confirmation.drawTextBox();
        fontRendererObj.drawSplitString(status, left + 10, top + 202, 300, 0xEBD99C);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        username.mouseClicked(x, y, button);
        password.mouseClicked(x, y, button);
        confirmation.mouseClicked(x, y, button);
    }

    @Override
    protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(previous);
            return;
        }
        if (key == Keyboard.KEY_TAB) {
            GuiTextField[] fields = { username, password, confirmation };
            int current = -1;
            for (int i = 0; i < fields.length; i++) if (fields[i].isFocused()) current = i;
            int next = (current + 1) % fields.length;
            if (registered && next == 0) next++;
            for (int i = 0; i < fields.length; i++) fields[i].setFocused(i == next);
            return;
        }
        username.textboxKeyTyped(character, key);
        password.textboxKeyTyped(character, key);
        confirmation.textboxKeyTyped(character, key);
    }

    @Override
    public void onGuiClosed() {
        closed = true;
        clearPasswords();
        computed = null;
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private final class PasswordField extends GuiTextField {

        PasswordField(int x, int y) {
            super(fontRendererObj, x, y, 300, 18);
            setMaxStringLength(128);
        }

        @Override
        public boolean textboxKeyTyped(char character, int key) {
            if (GuiScreen.isCtrlKeyDown() && (key == Keyboard.KEY_C || key == Keyboard.KEY_X)) return true;
            return super.textboxKeyTyped(character, key);
        }

        @Override
        public void drawTextBox() {
            String original = getText();
            int cursor = getCursorPosition();
            int selection = getSelectionEnd();
            char[] mask = new char[original.length()];
            Arrays.fill(mask, '*');
            setText(new String(mask));
            setCursorPosition(cursor);
            setSelectionPos(selection);
            super.drawTextBox();
            setText(original);
            setCursorPosition(cursor);
            setSelectionPos(selection);
        }
    }
}
