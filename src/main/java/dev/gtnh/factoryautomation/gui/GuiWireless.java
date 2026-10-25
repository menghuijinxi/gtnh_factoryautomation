package dev.gtnh.factoryautomation.gui;

import java.io.File;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.ae.wireless.WirelessChannels;
import dev.gtnh.factoryautomation.network.WirelessNetwork;
import dev.gtnh.factoryautomation.network.WirelessRequest;
import dev.gtnh.factoryautomation.network.WirelessSnapshot;

@SideOnly(Side.CLIENT)
public final class GuiWireless extends GuiContainer {

    private final Consumer<WirelessRequest> sender;
    private final WirelessSearchHistory history;
    private final WirelessCatalog catalog = new WirelessCatalog(WirelessNameSearch::matches);
    private GuiTextField search;
    private GuiTextField number;
    private GuiTextField name;
    private final GuiButton[] rows = new GuiButton[WirelessSnapshot.PAGE_SIZE];
    private final String[] rowLabels = new String[WirelessSnapshot.PAGE_SIZE];
    private final String[] rowChannels = new String[WirelessSnapshot.PAGE_SIZE];
    private final GuiButton[] deleteRows = new GuiButton[WirelessSnapshot.PAGE_SIZE];
    private String deleteNetwork = "";
    private String joinNetwork = "";
    private GuiButton previous;
    private GuiButton next;
    private GuiButton save;
    private GuiButton disconnect;
    private GuiButton join;
    private GuiButton back;
    private GuiButton create;
    private WirelessSnapshot snapshot;
    private int page;
    private int ticks;
    private boolean initializedFields;
    private String fieldsNetwork = "";
    private String serverNumber = "";
    private String serverName = "";

    public GuiWireless() {
        this(WirelessNetwork::request, HistoryHolder.history);
    }

    public GuiWireless(Consumer<WirelessRequest> sender) {
        this(sender, new WirelessSearchHistory(null));
    }

    GuiWireless(Consumer<WirelessRequest> sender, WirelessSearchHistory history) {
        super(new ContainerWireless());
        this.sender = sender;
        this.history = history;
        xSize = 300;
        ySize = 278;
    }

    private static String text(String key) {
        return StatCollector.translateToLocal("factoryautomation.wireless." + key);
    }

    @Override
    public void initGui() {
        String query = search == null ? history.query() : search.getText();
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
        name = new GuiTextField(fontRendererObj, guiLeft + 45, guiTop + 232, 178, 18);
        name.setMaxStringLength(NetworkDirectory.MAX_NAME);
        name.setText(editedName);
        for (int i = 0; i < rows.length; i++) {
            rows[i] = new GuiButton(i, guiLeft + 12, guiTop + 78 + i * 20, 234, 19, "");
            buttonList.add(rows[i]);
            deleteRows[i] = new GuiButton(30 + i, guiLeft + 250, guiTop + 78 + i * 20, 38, 19, text("delete"));
            buttonList.add(deleteRows[i]);
        }
        previous = new GuiButton(10, guiLeft + 12, guiTop + 259, 24, 18, "<");
        next = new GuiButton(11, guiLeft + 264, guiTop + 259, 24, 18, ">");
        save = new GuiButton(12, guiLeft + 231, guiTop + 232, 57, 18, text("save"));
        disconnect = new GuiButton(13, guiLeft + 194, guiTop + 28, 94, 18, text("disconnect"));
        join = new GuiButton(15, guiLeft + 194, guiTop + 28, 94, 18, text("join_selected"));
        back = new GuiButton(14, guiLeft + 12, guiTop + 5, 20, 18, "<");
        create = new GuiButton(16, guiLeft + 194, guiTop + 5, 94, 18, vacuumText("create"));
        buttonList.add(previous);
        buttonList.add(next);
        buttonList.add(save);
        buttonList.add(disconnect);
        buttonList.add(join);
        buttonList.add(back);
        buttonList.add(create);
        refreshButtons();
        ticks = 19;
    }

    public void receive(WirelessSnapshot message) {
        if (message.window != inventorySlots.windowId || search == null) return;
        boolean colorChanged = snapshot != null && message.vacuum && snapshot.vacuumColor != message.vacuumColor;
        if (colorChanged) {
            catalog.clear();
            snapshot.rows.clear();
            snapshot.total = 0;
            page = 0;
            deleteNetwork = "";
            joinNetwork = "";
            if (message.catalog && message.page != 0) {
                refreshButtons();
                requestCatalogPage();
                return;
            }
        }
        if (message.catalog) {
            if (!catalog.accept(message)) return;
            ticks = 0;
            // A partial refresh must not erase the last complete page or expose more than six GUI rows.
            message.rows.clear();
            if (snapshot != null) message.rows.addAll(snapshot.rows);
            message.total = snapshot == null ? 0 : snapshot.total;
        }
        boolean networkChanged = initializedFields && !message.network.equals(fieldsNetwork);
        snapshot = message;
        if (!message.catalog && !catalog.ready()) page = message.page;
        String receivedNumber = message.number == 0 ? "" : Integer.toString(message.number);
        if (!initializedFields || networkChanged
            || number.getText()
                .equals(serverNumber))
            number.setText(receivedNumber);
        if (!initializedFields || networkChanged
            || name.getText()
                .equals(serverName))
            name.setText(message.name);
        initializedFields = true;
        fieldsNetwork = message.network;
        serverNumber = receivedNumber;
        serverName = message.name;
        if (networkChanged) joinNetwork = "";
        filterRows();
        if (message.catalog && catalog.loading()) requestCatalogPage();
        else if (!message.catalog) refreshCatalog();
        else ticks = 0;
    }

    private void filterRows() {
        if (snapshot != null && catalog.ready()) {
            List<WirelessSnapshot.Row> filtered = catalog.search(search.getText());
            snapshot.total = filtered.size();
            page = Math.max(0, Math.min(page, Math.max(0, (filtered.size() - 1) / WirelessSnapshot.PAGE_SIZE)));
            snapshot.page = page;
            snapshot.rows.clear();
            int start = page * WirelessSnapshot.PAGE_SIZE;
            snapshot.rows
                .addAll(filtered.subList(start, Math.min(start + WirelessSnapshot.PAGE_SIZE, filtered.size())));
        }
        refreshButtons();
    }

    private void refreshCatalog() {
        ticks = 0;
        catalog.begin();
        requestCatalogPage();
    }

    private void requestCatalogPage() {
        sender.accept(
            new WirelessRequest(inventorySlots.windowId, WirelessRequest.CATALOG, catalog.page(), "", "", 0, ""));
    }

    private void refreshButtons() {
        boolean accessPoint = snapshot != null && snapshot.accessPoint;
        boolean vacuum = snapshot != null && snapshot.vacuum;
        boolean editable = accessPoint || vacuum;
        create.visible = vacuum;
        back.visible = snapshot != null && !accessPoint && !snapshot.energyReceiver;
        save.visible = editable;
        save.enabled = editable && !snapshot.network.isEmpty() && snapshot.number > 0;
        disconnect.visible = snapshot != null && !accessPoint;
        disconnect.enabled = snapshot != null && !snapshot.network.isEmpty();
        join.visible = accessPoint;
        join.enabled = false;
        number.setVisible(editable);
        name.setVisible(editable);
        previous.enabled = page > 0;
        next.enabled = snapshot != null && (page + 1) * WirelessSnapshot.PAGE_SIZE < snapshot.total;
        boolean deletionStillValid = false;
        boolean selectionStillValid = false;
        for (int i = 0; i < rows.length; i++) {
            boolean present = snapshot != null && i < snapshot.rows.size();
            rows[i].visible = present;
            rows[i].enabled = present && (!accessPoint || snapshot.rows.get(i).canJoin);
            deleteRows[i].visible = present && snapshot.rows.get(i).canDelete;
            deleteRows[i].enabled = deleteRows[i].visible;
            if (present) {
                WirelessSnapshot.Row row = snapshot.rows.get(i);
                boolean selected = accessPoint && row.canJoin && row.network.equals(joinNetwork);
                selectionStillValid |= selected;
                String label = (selected ? "> " : "") + "#" + row.number + " " + row.name;
                String state = vacuum ? vacuumText("status." + row.status) : text("status." + row.status);
                String suffix = vacuum ? state : state + " [" + row.loadedPoints + "/" + row.accessPoints + "]";
                rowChannels[i] = vacuum ? ""
                    : text("channels_short") + " "
                        + new WirelessChannels.Usage(row.usedChannels, row.totalChannels).format();
                int labelWidth = Math.max(0, rows[i].width - 18 - fontRendererObj.getStringWidth(rowChannels[i]));
                int nameWidth = Math.max(0, labelWidth - fontRendererObj.getStringWidth("  " + suffix));
                rowLabels[i] = fontRendererObj
                    .trimStringToWidth(fontRendererObj.trimStringToWidth(label, nameWidth) + "  " + suffix, labelWidth);
                rows[i].displayString = "";
                boolean armed = row.canDelete && row.network.equals(deleteNetwork);
                deletionStillValid |= armed;
                deleteRows[i].displayString = text(armed ? "confirm_delete" : "delete");
            }
        }
        if (!deletionStillValid) deleteNetwork = "";
        if (!selectionStillValid) joinNetwork = "";
        join.enabled = selectionStillValid;
    }

    private void send(int action, String network) {
        int editedNumber;
        try {
            // A name-only edit keeps its number even if a previously unbound point joined AE later.
            editedNumber = number.getText()
                .trim()
                .isEmpty() && snapshot != null ? snapshot.number
                    : Integer.parseInt(
                        number.getText()
                            .trim());
        } catch (NumberFormatException ignored) {
            editedNumber = 0;
        }
        sender.accept(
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
        if (++ticks >= (catalog.loading() ? 100 : 20)) {
            refreshCatalog();
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (snapshot == null) return;
        for (int i = 0; i < deleteRows.length; i++) {
            if (button != deleteRows[i] || i >= snapshot.rows.size() || !snapshot.rows.get(i).canDelete) continue;
            String id = snapshot.rows.get(i).network;
            if (id.equals(deleteNetwork)) {
                send(WirelessRequest.DELETE, id);
                deleteNetwork = "";
            } else deleteNetwork = id;
            refreshButtons();
            return;
        }
        deleteNetwork = "";
        if (button.id < rows.length && button.id >= 0 && button.id < snapshot.rows.size()) {
            WirelessSnapshot.Row row = snapshot.rows.get(button.id);
            if (snapshot.accessPoint) {
                if (row.canJoin) joinNetwork = row.network;
                refreshButtons();
            } else send(WirelessRequest.BIND, row.network);
        } else if (button == previous || button == next) {
            page += button == previous ? -1 : 1;
            filterRows();
        } else if (button == save) {
            send(WirelessRequest.RENAME, "");
        } else if (button == join && !joinNetwork.isEmpty()) {
            send(WirelessRequest.JOIN, joinNetwork);
        } else if (button == disconnect) {
            send(WirelessRequest.UNBIND, "");
        } else if (button == create) {
            send(WirelessRequest.CREATE, "");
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
        if (key == Keyboard.KEY_TAB) {
            boolean numberFocused = number.isFocused(), searchFocused = search.isFocused();
            boolean accessPoint = snapshot != null && (snapshot.accessPoint || snapshot.vacuum);
            search.setFocused(!accessPoint || !numberFocused && !searchFocused);
            number.setFocused(accessPoint && searchFocused);
            name.setFocused(accessPoint && numberFocused);
            return;
        }
        if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) && (number.isFocused() || name.isFocused())
            && save.enabled) {
            send(WirelessRequest.RENAME, "");
            return;
        }
        String oldSearch = search.getText();
        boolean consumed = search.textboxKeyTyped(typed, key);
        consumed |= number.textboxKeyTyped(typed, key);
        consumed |= name.textboxKeyTyped(typed, key);
        if (!oldSearch.equals(search.getText())) {
            page = 0;
            history.remember(search.getText());
            deleteNetwork = "";
            joinNetwork = "";
            filterRows();
        }
        if (!consumed && !search.isFocused() && !number.isFocused() && !name.isFocused()) super.keyTyped(typed, key);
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
        if (search != null) history.remember(search.getText());
        history.save();
        Keyboard.enableRepeatEvents(false);
        super.onGuiClosed();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        super.drawScreen(mouseX, mouseY, partialTicks);
        for (int i = 0; snapshot != null && i < snapshot.rows.size(); i++) {
            GuiButton button = rows[i];
            int color = button.enabled ? 0xFFFFFF : 0xA0A0A0;
            fontRendererObj.drawString(rowLabels[i], button.xPosition + 5, button.yPosition + 6, color);
            fontRendererObj.drawString(
                rowChannels[i],
                button.xPosition + button.width - 5 - fontRendererObj.getStringWidth(rowChannels[i]),
                button.yPosition + 6,
                0xB8DDB5);
        }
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
        for (int i = 0; snapshot != null && i < snapshot.rows.size(); i++) {
            GuiButton rowButton = rows[i];
            GuiButton deleteButton = deleteRows[i];
            boolean overRow = mouseX >= rowButton.xPosition && mouseX < rowButton.xPosition + rowButton.width;
            boolean overDelete = deleteButton.visible && mouseX >= deleteButton.xPosition
                && mouseX < deleteButton.xPosition + deleteButton.width;
            if ((!overRow && !overDelete) || mouseY < rowButton.yPosition
                || mouseY >= rowButton.yPosition + rowButton.height) continue;
            WirelessSnapshot.Row row = snapshot.rows.get(i);
            java.util.List<String> tooltip = new java.util.ArrayList<>();
            tooltip.add("#" + row.number + " " + row.name);
            if (!snapshot.vacuum) {
                tooltip.add(
                    StatCollector.translateToLocalFormatted(
                        "factoryautomation.wireless.points",
                        row.accessPoints,
                        row.loadedPoints));
                tooltip.add(
                    StatCollector.translateToLocalFormatted(
                        "factoryautomation.wireless.channels",
                        new WirelessChannels.Usage(row.usedChannels, row.totalChannels).format()));
                tooltip.add(text("channels_hint"));
            }
            if (overDelete) tooltip.add(snapshot.vacuum ? vacuumText("delete_warning") : text("delete_warning"));
            else if (snapshot.accessPoint) tooltip.add(
                text(
                    row.canJoin ? "join_hint"
                        : row.network.equals(snapshot.network) ? "current_network" : "join_unavailable"));
            drawHoveringText(tooltip, mouseX, mouseY, fontRendererObj);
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
        fontRendererObj.drawString(
            snapshot != null && snapshot.vacuum ? vacuumText("title")
                : text(snapshot != null && snapshot.energyReceiver ? "energy_title" : "title"),
            back.visible ? 38 : 12,
            9,
            0xFFFFFF);
        if (snapshot == null) return;
        String current = snapshot.number == 0 ? text("status.unbound") : "#" + snapshot.number + " " + snapshot.name;
        if (snapshot.energyReceiver)
            current = StatCollector.translateToLocalFormatted("factoryautomation.wireless.energy_source", current);
        fontRendererObj.drawString(fontRendererObj.trimStringToWidth(current, 173), 12, 28, 0xFFFFFF);
        String status = snapshot.vacuum ? vacuumText("status." + snapshot.status)
            : text("status." + snapshot.status) + " ["
                + snapshot.loadedPoints
                + "/"
                + snapshot.accessPoints
                + "]  "
                + text("channels_short")
                + " "
                + new WirelessChannels.Usage(snapshot.usedChannels, snapshot.totalChannels).format();
        fontRendererObj.drawString(fontRendererObj.trimStringToWidth(status, 180), 12, 39, 0xB8DDB5);
        if (snapshot.accessPoint || snapshot.vacuum) {
            fontRendererObj.drawString(text("number"), 12, 212, 0xFFFFFF);
            fontRendererObj.drawString(text("name"), 12, 237, 0xFFFFFF);
        } else if (!snapshot.error.isEmpty()) {
            fontRendererObj.drawString(text("error." + snapshot.error), 12, 212, 0xF0AAAA);
        } else if (snapshot.energyReceiver) {
            fontRendererObj.drawString(text("energy_hint"), 12, 198, 0xB8DDB5);
            fontRendererObj.drawString(
                StatCollector.translateToLocalFormatted(
                    "factoryautomation.wireless.energy_rate",
                    String.format(java.util.Locale.ROOT, "%.2f", snapshot.transferRate)),
                12,
                212,
                0xB8DDB5);
        }
        if ((snapshot.accessPoint || snapshot.vacuum) && !snapshot.error.isEmpty()) {
            fontRendererObj.drawString(text("error." + snapshot.error), 45, 198, 0xF0AAAA);
        }
        int pages = Math.max(1, (snapshot.total + WirelessSnapshot.PAGE_SIZE - 1) / WirelessSnapshot.PAGE_SIZE);
        if (!deleteNetwork.isEmpty()) fontRendererObj
            .drawString(snapshot.vacuum ? vacuumText("delete_confirm") : text("delete_confirm"), 12, 198, 0xF0C58B);
        else if (snapshot.vacuum && snapshot.error.isEmpty()) fontRendererObj
            .drawString(fontRendererObj.trimStringToWidth(vacuumText("hint"), xSize - 24), 12, 198, 0xB8DDB5);
        else if (snapshot.accessPoint && snapshot.error.isEmpty()) fontRendererObj.drawString(
            fontRendererObj.trimStringToWidth(
                text(
                    snapshot.network.isEmpty() ? "auto_hint"
                        : joinNetwork.isEmpty() ? "join_hint" : "join_selected_hint"),
                xSize - 24),
            12,
            198,
            0xB8DDB5);
        String count = (page + 1) + " / " + pages + "  (" + snapshot.total + ")";
        fontRendererObj.drawString(count, (xSize - fontRendererObj.getStringWidth(count)) / 2, 264, 0xFFFFFF);
    }

    private static final class HistoryHolder {

        private static final WirelessSearchHistory history = new WirelessSearchHistory(
            new File(Minecraft.getMinecraft().mcDataDir, "config/factoryautomation-client.cfg"));
    }

    private static String vacuumText(String key) {
        return StatCollector.translateToLocal("factoryautomation.vacuum.channel." + key);
    }
}
