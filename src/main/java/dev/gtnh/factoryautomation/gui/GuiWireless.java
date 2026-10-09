package dev.gtnh.factoryautomation.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.network.WirelessNetwork;
import dev.gtnh.factoryautomation.network.WirelessRequest;
import dev.gtnh.factoryautomation.network.WirelessSnapshot;

@SideOnly(Side.CLIENT)
public final class GuiWireless extends GuiContainer {

    private GuiTextField search;
    private GuiTextField number;
    private GuiTextField name;
    private final GuiButton[] rows = new GuiButton[WirelessSnapshot.PAGE_SIZE];
    private GuiButton previous;
    private GuiButton next;
    private GuiButton save;
    private GuiButton disconnect;
    private GuiButton back;
    private WirelessSnapshot snapshot;
    private int page;
    private int ticks;
    private boolean initializedFields;

    public GuiWireless() {
        super(new ContainerWireless());
        xSize = 300;
        ySize = 248;
    }

    private static String text(String key) {
        return StatCollector.translateToLocal("factoryautomation.wireless." + key);
    }

    @Override
    public void initGui() {
        String query = search == null ? "" : search.getText();
        String editedNumber = number == null ? "" : number.getText();
        String editedName = name == null ? "" : name.getText();
        super.initGui();
        Keyboard.enableRepeatEvents(true);
        search = new GuiTextField(fontRendererObj, guiLeft + 12, guiTop + 53, 276, 18);
        search.setMaxStringLength(NetworkDirectory.MAX_NAME);
        search.setText(query);
        number = new GuiTextField(fontRendererObj, guiLeft + 45, guiTop + 207, 60, 18);
        number.setMaxStringLength(10);
        number.setText(editedNumber);
        name = new GuiTextField(fontRendererObj, guiLeft + 113, guiTop + 207, 110, 18);
        name.setMaxStringLength(NetworkDirectory.MAX_NAME);
        name.setText(editedName);
        for (int i = 0; i < rows.length; i++) {
            rows[i] = new GuiButton(i, guiLeft + 12, guiTop + 78 + i * 20, 276, 19, "");
            buttonList.add(rows[i]);
        }
        previous = new GuiButton(10, guiLeft + 12, guiTop + 229, 24, 18, "<");
        next = new GuiButton(11, guiLeft + 264, guiTop + 229, 24, 18, ">");
        save = new GuiButton(12, guiLeft + 231, guiTop + 207, 57, 18, text("save"));
        disconnect = new GuiButton(13, guiLeft + 194, guiTop + 28, 94, 18, text("disconnect"));
        back = new GuiButton(14, guiLeft + 12, guiTop + 5, 20, 18, "<");
        buttonList.add(previous);
        buttonList.add(next);
        buttonList.add(save);
        buttonList.add(disconnect);
        buttonList.add(back);
        refreshButtons();
        ticks = 19;
    }

    public void receive(WirelessSnapshot message) {
        if (message.window != inventorySlots.windowId || !message.search.equals(search.getText())) return;
        snapshot = message;
        page = message.page;
        if (!initializedFields) {
            number.setText(Integer.toString(message.number));
            name.setText(message.name);
            initializedFields = true;
        }
        refreshButtons();
    }

    private void refreshButtons() {
        boolean accessPoint = snapshot != null && snapshot.accessPoint;
        back.visible = snapshot != null && !accessPoint;
        save.visible = accessPoint;
        save.enabled = accessPoint;
        disconnect.visible = snapshot != null && !accessPoint;
        disconnect.enabled = snapshot != null && !snapshot.network.isEmpty();
        number.setVisible(accessPoint);
        name.setVisible(accessPoint);
        previous.enabled = page > 0;
        next.enabled = snapshot != null && (page + 1) * WirelessSnapshot.PAGE_SIZE < snapshot.total;
        for (int i = 0; i < rows.length; i++) {
            boolean present = snapshot != null && i < snapshot.rows.size();
            rows[i].visible = present;
            rows[i].enabled = present && !accessPoint;
            if (present) {
                WirelessSnapshot.Row row = snapshot.rows.get(i);
                String label = "#" + row.number + " " + row.name;
                String state = text("status." + row.status);
                rows[i].displayString = fontRendererObj.trimStringToWidth(label, 186) + "  " + state;
            }
        }
    }

    private void send(int action, String network) {
        int editedNumber;
        try {
            editedNumber = Integer.parseInt(number.getText());
        } catch (NumberFormatException ignored) {
            editedNumber = 0;
        }
        WirelessNetwork.request(
            new WirelessRequest(
                inventorySlots.windowId,
                action,
                page,
                search.getText(),
                network,
                editedNumber,
                name.getText()));
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        search.updateCursorCounter();
        number.updateCursorCounter();
        name.updateCursorCounter();
        if (++ticks % 20 == 0) send(WirelessRequest.LIST, "");
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (snapshot == null) return;
        if (button.id < rows.length && button.id >= 0 && button.id < snapshot.rows.size()) {
            send(WirelessRequest.BIND, snapshot.rows.get(button.id).network);
        } else if (button == previous || button == next) {
            page += button == previous ? -1 : 1;
            send(WirelessRequest.LIST, "");
        } else if (button == save) {
            send(WirelessRequest.RENAME, "");
        } else if (button == disconnect) {
            send(WirelessRequest.UNBIND, "");
        } else if (button == back) {
            send(WirelessRequest.RETURN_HATCH, "");
        }
    }

    @Override
    protected void keyTyped(char typed, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            super.keyTyped(typed, key);
            return;
        }
        String oldSearch = search.getText();
        boolean consumed = search.textboxKeyTyped(typed, key);
        consumed |= number.textboxKeyTyped(typed, key);
        consumed |= name.textboxKeyTyped(typed, key);
        if (!oldSearch.equals(search.getText())) {
            page = 0;
            snapshot = null;
            refreshButtons();
            send(WirelessRequest.LIST, "");
        }
        if (!consumed) super.keyTyped(typed, key);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        search.mouseClicked(x, y, button);
        number.mouseClicked(x, y, button);
        name.mouseClicked(x, y, button);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        super.onGuiClosed();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        super.drawScreen(mouseX, mouseY, partialTicks);
        if (back.visible && mouseX >= back.xPosition
            && mouseX < back.xPosition + back.width
            && mouseY >= back.yPosition
            && mouseY < back.yPosition + back.height) {
            drawHoveringText(
                java.util.Collections.singletonList(text("return_hatch")),
                mouseX,
                mouseY,
                fontRendererObj);
        }
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xFF282828);
        search.drawTextBox();
        number.drawTextBox();
        name.drawTextBox();
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        fontRendererObj.drawString(text("title"), back.visible ? 38 : 12, 9, 0xFFFFFF);
        if (snapshot == null) return;
        String current = snapshot.number == 0 ? text("status.unbound") : "#" + snapshot.number + " " + snapshot.name;
        fontRendererObj.drawString(fontRendererObj.trimStringToWidth(current, 173), 12, 28, 0xFFFFFF);
        fontRendererObj.drawString(text("status." + snapshot.status), 12, 39, 0xB8DDB5);
        if (snapshot.accessPoint) fontRendererObj.drawString(text("number"), 12, 212, 0xFFFFFF);
        else if (!snapshot.error.isEmpty()) {
            fontRendererObj.drawString(text("error." + snapshot.error), 12, 212, 0xF0AAAA);
        }
        if (snapshot.accessPoint && !snapshot.error.isEmpty()) {
            fontRendererObj.drawString(text("error." + snapshot.error), 45, 198, 0xF0AAAA);
        }
        int pages = Math.max(1, (snapshot.total + WirelessSnapshot.PAGE_SIZE - 1) / WirelessSnapshot.PAGE_SIZE);
        String count = (page + 1) + " / " + pages + "  (" + snapshot.total + ")";
        fontRendererObj.drawString(count, (xSize - fontRendererObj.getStringWidth(count)) / 2, 234, 0xFFFFFF);
    }
}
