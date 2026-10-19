package dev.gtnh.factoryautomation.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEStack;
import appeng.container.AEBaseContainer;
import appeng.container.implementations.ContainerCraftingTerm;
import appeng.container.implementations.ContainerInterfaceTerminal;
import appeng.container.implementations.ContainerPatternTerm;
import appeng.container.implementations.ContainerPatternTermEx;
import dev.gtnh.factoryautomation.ae.terminal.TerminalContainer;
import dev.gtnh.factoryautomation.ae.terminal.TerminalMode;
import dev.gtnh.factoryautomation.ae.terminal.TerminalSession;

/** Native terminal controls, with a separate recipe detail dialog only when an interface pattern is selected. */
public final class TerminalPanel {

    public static final int RECIPE_HEIGHT = 52;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final AEBaseContainer container;
    private final TerminalSession session;
    private final Map<GuiButton, Runnable> buttons = new LinkedHashMap<>();
    private GuiTextField multiplier, amount, detailMultiplier;
    private GuiButton sendButton;
    private final List<GuiButton> nativeButtons = new ArrayList<>();
    private boolean detailsOpen, pending;
    private String lastToken = "", lastState = "", machineHint = "";
    private int screenWidth, screenHeight, left, top, nativeWidth, nativeHeight, x, y, w, h, outputIndex, page;
    private ICraftingPatternDetails details;

    public TerminalPanel(AEBaseContainer container) {
        this.container = container;
        session = ((TerminalContainer) container).factoryautomation$terminal();
    }

    public static String text(String key) {
        return StatCollector.translateToLocal("factoryautomation.terminal." + key);
    }

    public void layout(int width, int height, int guiLeft, int guiTop, int guiWidth, int guiHeight) {
        screenWidth = width;
        screenHeight = height;
        left = guiLeft;
        top = guiTop;
        nativeWidth = guiWidth;
        nativeHeight = guiHeight;
    }

    public void initButtons(List<GuiButton> buttonList, int tabX, int tabY) {
        // Replace only the universal terminal's page buttons; its magnet and restock controls remain native.
        buttonList.removeIf(
            button -> button instanceof com.glodblock.github.client.gui.GuiFCImgButton icon && icon.xPosition == tabX
                && icon.getSetting()
                    .endsWith("_TEM"));
        nativeButtons.clear();
        TerminalMode current = container instanceof ContainerPatternTermEx ? TerminalMode.EXPANDED
            : container instanceof ContainerPatternTerm ? TerminalMode.PATTERN
                : container instanceof ContainerInterfaceTerminal ? TerminalMode.INTERFACE
                    : container instanceof ContainerCraftingTerm ? TerminalMode.CRAFTING : TerminalMode.INVENTORY;
        for (TerminalMode mode : TerminalMode.values()) if (mode != current) {
            GuiButton button = new TerminalModeButton(tabX, tabY, mode);
            nativeButtons.add(button);
            buttonList.add(button);
            tabY += 20;
        }
        if (container instanceof ContainerPatternTerm) {
            sendButton = new GuiButton(0, left + 120, recipeTop() + 22, 65, 18, text("send_short"));
            nativeButtons.add(sendButton);
            buttonList.add(sendButton);
        }
    }

    private int recipeTop() {
        return top + nativeHeight - 166 - RECIPE_HEIGHT;
    }

    public boolean action(GuiButton button) {
        if (button instanceof TerminalModeButton tab) {
            mode(tab.mode);
            return true;
        }
        if (button == sendButton) {
            command("send", tag -> tag.setString("multiplier", multiplier == null ? "1" : multiplier.getText()));
            return true;
        }
        return false;
    }

    private void command(String action, java.util.function.Consumer<NBTTagCompound> fields) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("action", action);
        fields.accept(tag);
        session.request.send(tag);
        pending = true;
    }

    private void mode(TerminalMode mode) {
        command("mode", tag -> tag.setInteger("mode", mode.ordinal()));
    }

    private void resize(String operation) {
        command("resize", tag -> {
            tag.setString("operation", operation);
            tag.setString(
                "token",
                session.state.get()
                    .getString("token"));
            tag.setString("count", operation.equals("set") ? amount.getText() : detailMultiplier.getText());
            tag.setInteger("output", outputIndex);
        });
    }

    private void field(boolean quantity, int fx, int fy, int fw) {
        GuiTextField value = quantity ? amount : detailsOpen ? detailMultiplier : multiplier;
        if (value == null) {
            value = new GuiTextField(mc.fontRenderer, fx, fy, fw, 16);
            value.setMaxStringLength(19);
            value.setText(
                quantity && details != null && outputIndex < details.getAEOutputs().length
                    ? Long.toString(details.getAEOutputs()[outputIndex].getStackSize())
                    : "1");
        }
        value.xPosition = fx;
        value.yPosition = fy;
        value.width = fw;
        if (quantity) amount = value;
        else if (detailsOpen) detailMultiplier = value;
        else multiplier = value;
    }

    private void button(String label, int bx, int by, int bw, Runnable action) {
        GuiButton button = new GuiButton(0, bx, by, bw, 18, mc.fontRenderer.trimStringToWidth(text(label), bw - 6));
        button.enabled = !pending || label.equals("close")
            || label.equals("next")
            || label.equals("previous")
            || label.equals("output");
        buttons.put(button, action);
    }

    public void draw(int mouseX, int mouseY) {
        // Interface terminals finish their native render with item lighting enabled.
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glColor4f(1, 1, 1, 1);
        NBTTagCompound state = session.state.get();
        String currentState = state.toString();
        if (!currentState.equals(lastState)) {
            pending = false;
            lastState = currentState;
        }
        String token = state.getString("token");
        if (!token.isEmpty() && !token.equals(lastToken) && state.hasKey("pattern")) {
            boolean first = !detailsOpen;
            lastToken = token;
            detailsOpen = true;
            ItemStack pattern = ItemStack.loadItemStackFromNBT(state.getCompoundTag("pattern"));
            details = pattern != null && pattern.getItem() instanceof ICraftingPatternItem item
                ? item.getPatternForItem(pattern.copy(), mc.theWorld)
                : null;
            if (first) {
                outputIndex = 0;
                page = 0;
            }
            if (details != null) {
                IAEStack<?>[] outputs = details.getAEOutputs();
                if (outputIndex >= outputs.length || outputs[outputIndex] == null) {
                    outputIndex = 0;
                    while (outputIndex < outputs.length && outputs[outputIndex] == null) outputIndex++;
                }
                if (outputIndex < outputs.length && amount != null && !amount.isFocused())
                    amount.setText(Long.toString(outputs[outputIndex].getStackSize()));
            }
        }
        buttons.clear();
        for (GuiButton button : nativeButtons) button.enabled = !pending && !detailsOpen;
        if (container instanceof ContainerPatternTerm) drawRecipe();
        if (detailsOpen) {
            w = Math.min(390, screenWidth - 16);
            h = Math.min(282, screenHeight - 12);
            x = (screenWidth - w) / 2;
            y = (screenHeight - h) / 2;
            Gui.drawRect(0, 0, screenWidth, screenHeight, 0xA0000000);
            frame(x, y, w, h);
            label(text("details"), x + 6, y + 5, 0xFF404040, w - 38);
            button("close", x + w - 27, y + 2, 24, this::closePanel);
            drawDetails();
            String message = state.getString("message");
            if (!message.isEmpty()) {
                int color = state.getBoolean("error") ? 0xFF9A2020 : 0xFF206020;
                String local = text(message);
                if (local.equals("factoryautomation.terminal." + message))
                    local = text("operation_failed") + " (" + message + ")";
                List<String> lines = mc.fontRenderer.listFormattedStringToWidth(local, w - 12);
                for (int i = 0; i < Math.min(3, lines.size()); i++)
                    label(lines.get(i), x + 6, y + h - 33 + i * 10, color, w - 12);
            }
        }
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glColor4f(1, 1, 1, 1);
        for (GuiButton button : buttons.keySet()) button.drawButton(mc, mouseX, mouseY);
        if (container instanceof ContainerPatternTerm && !detailsOpen && multiplier != null) multiplier.drawTextBox();
        if (detailsOpen && details != null && !details.isCraftable()) {
            detailMultiplier.drawTextBox();
            amount.drawTextBox();
        }
        if (!detailsOpen && container instanceof ContainerPatternTerm
            && mouseX >= left + 8
            && mouseX < left + 185
            && mouseY >= recipeTop()
            && mouseY < recipeTop() + 20
            && mc.currentScreen instanceof appeng.client.gui.AEBaseGui gui)
            gui.drawHoveringText(java.util.Arrays.asList(machineHint.split("\n")), mouseX, mouseY);
    }

    private void drawRecipe() {
        int row = recipeTop();
        NBTTagCompound ref = session.state.get()
            .getCompoundTag("reference");
        String map = ref.getString("map");
        String machine = map.isEmpty() ? text("machine_missing") : StatCollector.translateToLocal(map);
        machineHint = machine;
        label(machine, left + 8, row, 0xFF404040, 177);
        String conditions = map.isEmpty() ? "" : ref.getInteger("eut") + " EU/t · " + ref.getInteger("duration") + " t";
        if (!conditions.isEmpty()) machineHint += "\n" + conditions;
        NBTTagList catalysts = ref.getTagList("catalysts", 10);
        for (int i = 0; i < catalysts.tagCount(); i++) {
            ItemStack catalyst = ItemStack.loadItemStackFromNBT(catalysts.getCompoundTagAt(i));
            if (catalyst != null) {
                conditions += " · " + catalyst.getDisplayName();
                machineHint += "\n" + text("catalyst") + " " + catalyst.getDisplayName();
            }
        }
        label(conditions, left + 8, row + 10, 0xFF606060, 177);
        label(text("multiplier_short"), left + 8, row + 27, 0xFF404040, 35);
        // These coordinates are inside the native terminal frame, before the editable recipe slots.
        boolean detail = detailsOpen;
        detailsOpen = false;
        field(false, left + 45, row + 23, 69);
        detailsOpen = detail;
        String message = session.state.get()
            .getString("message");
        if (!message.isEmpty()) label(
            text(message),
            left + 8,
            row + 42,
            session.state.get()
                .getBoolean("error") ? 0xFF9A2020 : 0xFF206020,
            177);
    }

    private static void frame(int x, int y, int width, int height) {
        Gui.drawRect(x - 1, y - 1, x + width + 1, y + height + 1, 0xFF000000);
        Gui.drawRect(x, y, x + width, y + height, 0xFF555555);
        Gui.drawRect(x, y, x + width - 2, y + height - 2, 0xFFFFFFFF);
        Gui.drawRect(x + 2, y + 2, x + width - 2, y + height - 2, 0xFFC6C6C6);
    }

    private void drawDetails() {
        if (details == null) {
            label(text("invalid_pattern"), x + 6, y + 27, 0xFF9A2020, w - 12);
            return;
        }
        IAEStack<?>[] outputs = details.getAEOutputs();
        if (!details.isCraftable()) {
            label(text("multiplier"), x + 6, y + 25, 0xFF404040, w - 12);
            field(false, x + 6, y + 38, 96);
            button("multiply", x + 108, y + 37, 68, () -> resize("multiply"));
            button("double", x + 180, y + 37, 46, () -> resize("double"));
            button("halve", x + 230, y + 37, 46, () -> resize("halve"));
            label(text("output_amount"), x + 6, y + 61, 0xFF404040, w - 12);
            field(true, x + 6, y + 74, 150);
            button("set", x + 162, y + 73, 64, () -> resize("set"));
            button("output", x + 230, y + 73, Math.max(48, w - 236), () -> {
                if (outputs.length > 0) {
                    do {
                        outputIndex = (outputIndex + 1) % outputs.length;
                    } while (outputs[outputIndex] == null);
                    amount.setText(Long.toString(outputs[outputIndex].getStackSize()));
                }
            });
        } else label(text("crafting_fixed"), x + 6, y + 28, 0xFF705020, w - 12);
        List<String> resources = new ArrayList<>();
        resources.add(text("inputs"));
        for (IAEStack<?> stack : details.getAEInputs())
            if (stack != null) resources.add(stack.getStackSize() + " × " + stack.getDisplayName());
        resources.add(text("outputs"));
        for (int i = 0; i < outputs.length; i++) if (outputs[i] != null) resources
            .add((i == outputIndex ? "> " : "") + outputs[i].getStackSize() + " × " + outputs[i].getDisplayName());
        int startY = y + 101, perPage = Math.max(2, (h - 157) / 11);
        int pages = Math.max(1, (resources.size() + perPage - 1) / perPage);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < perPage && page * perPage + i < resources.size(); i++)
            label(resources.get(page * perPage + i), x + 6, startY + i * 11, 0xFF404040, w - 12);
        button("previous", x + 6, y + h - 54, 44, () -> page = Math.max(0, page - 1));
        button("next", x + 54, y + h - 54, 44, () -> page = Math.min(pages - 1, page + 1));
        label((page + 1) + " / " + pages, x + 105, y + h - 49, 0xFF404040, w - 111);
    }

    private void label(String value, int lx, int ly, int color, int maxWidth) {
        mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(value, Math.max(0, maxWidth)), lx, ly, color);
    }

    public boolean mouse() {
        int mx = Mouse.getEventX() * screenWidth / mc.displayWidth;
        int my = screenHeight - Mouse.getEventY() * screenHeight / mc.displayHeight - 1;
        if (Mouse.getEventButtonState()) {
            GuiTextField focusedMultiplier = detailsOpen ? detailMultiplier : multiplier;
            if (editsAmounts() && focusedMultiplier != null)
                focusedMultiplier.mouseClicked(mx, my, Mouse.getEventButton());
            if (detailsOpen && editsAmounts() && amount != null) amount.mouseClicked(mx, my, Mouse.getEventButton());
            for (var entry : buttons.entrySet()) if (Mouse.getEventButton() == 0 && entry.getKey()
                .mousePressed(mc, mx, my)) {
                    entry.getKey()
                        .func_146113_a(mc.getSoundHandler());
                    entry.getValue()
                        .run();
                    return true;
                }
        }
        return detailsOpen || multiplier != null && multiplier.isFocused()
            && mx >= multiplier.xPosition
            && mx < multiplier.xPosition + multiplier.width
            && my >= multiplier.yPosition
            && my < multiplier.yPosition + 16;
    }

    public boolean key(char typed, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (detailsOpen) {
                closePanel();
                return true;
            }
            if (multiplier != null) multiplier.setFocused(false);
            if (detailMultiplier != null) detailMultiplier.setFocused(false);
            if (amount != null) amount.setFocused(false);
            return false;
        }
        GuiTextField focusedMultiplier = detailsOpen ? detailMultiplier : multiplier;
        if (focusedMultiplier != null && focusedMultiplier.isFocused() && editsAmounts()) {
            if (typed >= '0' && typed <= '9' || Character.isISOControl(typed))
                focusedMultiplier.textboxKeyTyped(typed, key);
            return true;
        }
        if (detailsOpen && editsAmounts() && amount != null && amount.isFocused()) {
            if (typed >= '0' && typed <= '9' || Character.isISOControl(typed)) amount.textboxKeyTyped(typed, key);
            return true;
        }
        return detailsOpen;
    }

    private boolean editsAmounts() {
        return detailsOpen ? details != null && !details.isCraftable() : container instanceof ContainerPatternTerm;
    }

    private void closePanel() {
        detailsOpen = false;
        if (multiplier != null) multiplier.setFocused(false);
        if (detailMultiplier != null) detailMultiplier.setFocused(false);
        if (amount != null) amount.setFocused(false);
    }

    public boolean covers(int bx, int by, int bw, int bh) {
        if (detailsOpen) return true;
        for (GuiButton button : nativeButtons) if (button.visible && bx < button.xPosition + button.width
            && bx + bw > button.xPosition
            && by < button.yPosition + button.height
            && by + bh > button.yPosition) return true;
        return false;
    }
}
