package dev.gtnh.factoryautomation.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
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
import dev.gtnh.factoryautomation.ae.pattern.PatternRecipe;
import dev.gtnh.factoryautomation.ae.terminal.TerminalContainer;
import dev.gtnh.factoryautomation.ae.terminal.TerminalMode;
import dev.gtnh.factoryautomation.ae.terminal.TerminalSession;

/** Controls embedded in the native terminal; interface edits commit on Enter, Tab or focus loss. */
public final class TerminalPanel {

    public static final int RECIPE_HEIGHT = 52;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final AEBaseContainer container;
    private final TerminalSession session;
    private GuiTextField multiplier, interfaceMultiplier;
    private GuiButton sendButton, subnetButton;
    private final List<GuiButton> nativeButtons = new ArrayList<>();
    private boolean pending;
    private String lastToken = "", lastState = "", machineHint = "", savedMultiplier = "1", editError = "";
    private int screenWidth, screenHeight, left, top, nativeWidth, nativeHeight;
    private Runnable queuedRequest;
    private long nextRequestTick;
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
        subnetButton = null;
        sendButton = null;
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
        if (current == TerminalMode.INVENTORY) {
            String label = subnetButtonText();
            int buttonWidth = Math.max(24, mc.fontRenderer.getStringWidth(label) + 6);
            subnetButton = new GuiButton(0xFA, left - buttonWidth, tabY, buttonWidth, 18, label);
            nativeButtons.add(subnetButton);
            buttonList.add(subnetButton);
        }
    }

    public void layoutSubnetButton(List<GuiButton> buttonList) {
        if (subnetButton == null) return;
        // AE adds the optional crafting-status button after initCustomButtons returns.
        for (GuiButton button : buttonList) if (button != subnetButton && button.visible
            && button.xPosition == left - 18)
            subnetButton.yPosition = Math.max(subnetButton.yPosition, button.yPosition + 20);
    }

    private int recipeTop() {
        return top + nativeHeight - 166 - RECIPE_HEIGHT;
    }

    public boolean action(GuiButton button) {
        if (button instanceof TerminalModeButton tab) {
            finishInterfaceEdit();
            enqueue(() -> mode(tab.mode));
            return true;
        }
        if (button == subnetButton) {
            changeSubnet(1);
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

    private void enqueue(Runnable request) {
        if (pending || clientTick() < nextRequestTick) queuedRequest = request;
        else request.run();
    }

    private long clientTick() {
        return mc.theWorld == null ? 0 : mc.theWorld.getTotalWorldTime();
    }

    public void select(long id, int slot) {
        finishInterfaceEdit();
        enqueue(() -> command("detail", tag -> {
            tag.setLong("interface", id);
            tag.setInteger("slot", slot);
        }));
    }

    private void syncState() {
        NBTTagCompound state = session.state.get();
        String currentState = state.toString();
        if (!currentState.equals(lastState)) {
            if (pending) nextRequestTick = clientTick() + 2;
            pending = false;
            lastState = currentState;
        }
        String token = state.getString("token");
        if (!token.isEmpty() && !token.equals(lastToken) && state.hasKey("pattern")) {
            lastToken = token;
            ItemStack pattern = ItemStack.loadItemStackFromNBT(state.getCompoundTag("pattern"));
            details = pattern != null && pattern.getItem() instanceof ICraftingPatternItem item
                ? item.getPatternForItem(pattern.copy(), mc.theWorld)
                : null;
            savedMultiplier = Long.toString(Math.max(1, state.getLong("multiplier")));
            editError = "";
            if (interfaceMultiplier != null) {
                interfaceMultiplier.setText(savedMultiplier);
                interfaceMultiplier.setFocused(false);
            }
        }
        if (!pending && queuedRequest != null && clientTick() >= nextRequestTick) {
            Runnable request = queuedRequest;
            queuedRequest = null;
            request.run();
        }
    }

    public void draw(int mouseX, int mouseY) {
        // Interface terminals finish their native render with item lighting enabled.
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glColor4f(1, 1, 1, 1);
        syncState();
        for (GuiButton button : nativeButtons) button.enabled = !pending && queuedRequest == null;
        if (subnetButton != null) {
            subnetButton.displayString = subnetButtonText();
            subnetButton.width = Math.max(24, mc.fontRenderer.getStringWidth(subnetButton.displayString) + 6);
            subnetButton.xPosition = left - subnetButton.width;
            if (mouseX >= subnetButton.xPosition && mouseX < subnetButton.xPosition + subnetButton.width
                && mouseY >= subnetButton.yPosition && mouseY < subnetButton.yPosition + subnetButton.height
                && mc.currentScreen instanceof appeng.client.gui.AEBaseGui gui)
                gui.drawHoveringText(subnetTooltip(), mouseX, mouseY);
        }
        if (container instanceof ContainerPatternTerm) {
            drawRecipe();
            multiplier.drawTextBox();
            if (mouseX >= left + 8 && mouseX < left + 185
                && mouseY >= recipeTop()
                && mouseY < recipeTop() + 20
                && mc.currentScreen instanceof appeng.client.gui.AEBaseGui gui)
                gui.drawHoveringText(java.util.Arrays.asList(machineHint.split("\n")), mouseX, mouseY);
        }
        if (container instanceof ContainerInterfaceTerminal) drawInterface(mouseX, mouseY);
    }

    private void changeSubnet(int direction) {
        NBTTagList options = session.state.get().getTagList("subnets", 10);
        if (pending || queuedRequest != null || options.tagCount() < 2) return;
        String current = session.state.get().getString("subnet");
        int index = 0;
        for (int i = 0; i < options.tagCount(); i++) if (options.getCompoundTagAt(i).getString("id").equals(current)) {
            index = i;
            break;
        }
        int next = (index + direction + options.tagCount()) % options.tagCount();
        String selection = options.getCompoundTagAt(next).getString("id");
        NBTTagCompound request = new NBTTagCompound();
        request.setString("action", "inventoryView");
        request.setString("subnet", selection);
        session.request.send(request);
        pending = true;
    }

    private String subnetButtonText() {
        NBTTagCompound selected = selectedSubnet();
        if (selected == null) return text("subnet.button_all");
        return switch (selected.getString("kind")) {
            case "local" -> text("subnet.button_local");
            case "network" -> String.format(text("subnet.button_child"), selected.getInteger("index"));
            default -> text("subnet.button_all");
        };
    }

    private NBTTagCompound selectedSubnet() {
        NBTTagCompound state = session.state.get();
        String selected = state.getString("subnet");
        NBTTagList options = state.getTagList("subnets", 10);
        for (int i = 0; i < options.tagCount(); i++) {
            NBTTagCompound option = options.getCompoundTagAt(i);
            if (option.getString("id").equals(selected)) return option;
        }
        return null;
    }

    private List<String> subnetTooltip() {
        NBTTagCompound selected = selectedSubnet();
        List<String> lines = new ArrayList<>();
        String scope = text("subnet.all");
        if (selected != null) {
            scope = switch (selected.getString("kind")) {
                case "local" -> text("subnet.local");
                case "network" -> String.format(
                    text("subnet.child"),
                    selected.getInteger("index"),
                    selected.getInteger("dimension"),
                    selected.getInteger("x"),
                    selected.getInteger("y"),
                    selected.getInteger("z"));
                default -> text("subnet.all");
            };
        }
        lines.add(String.format(text("subnet.current"), scope));
        lines.add(text("subnet.hint"));
        return lines;
    }

    private void drawInterface(int mouseX, int mouseY) {
        if (interfaceMultiplier == null) {
            interfaceMultiplier = new GuiTextField(mc.fontRenderer, 0, 0, 44, 12);
            interfaceMultiplier.setMaxStringLength(19);
            interfaceMultiplier.setText(savedMultiplier);
        }
        interfaceMultiplier.xPosition = left + 154;
        interfaceMultiplier.yPosition = top + 13;
        interfaceMultiplier.setEnabled(canEditInterface() && !pending && queuedRequest == null);
        String message = editError.isEmpty() ? session.state.get()
            .getString("message") : editError;
        boolean error = !editError.isEmpty() || session.state.get()
            .getBoolean("error");
        int color = error ? 0xFF9A2020 : 0xFF404040;
        label(text("multiplier_short"), left + 130, top + 16, color, 22);
        interfaceMultiplier.setTextColor(error ? 0xFFFF7070 : 0xFFE0E0E0);
        interfaceMultiplier.drawTextBox();
        if (mouseX >= left + 129 && mouseX < left + 200
            && mouseY >= top + 12
            && mouseY < top + 28
            && mc.currentScreen instanceof appeng.client.gui.AEBaseGui gui) {
            List<String> hint = new ArrayList<>();
            hint.add(text("multiplier"));
            hint.add(
                text(
                    details == null ? "interface_hint"
                        : details.isCraftable() ? "crafting_fixed" : "interface_commit"));
            if (details != null) {
                hint.add(text("interface_basis"));
                resources(hint, "inputs", details.getAEInputs());
                resources(hint, "outputs", details.getAEOutputs());
            }
            if (!message.isEmpty()) hint.add((error ? "§c" : "§a") + text(message));
            gui.drawHoveringText(hint, mouseX, mouseY);
        }
    }

    private void resources(List<String> lines, String title, IAEStack<?>[] stacks) {
        lines.add(text(title));
        int count = 0;
        for (IAEStack<?> stack : stacks) if (stack != null) {
            if (++count > 6) {
                lines.add("…");
                break;
            }
            lines.add(stack.getStackSize() + " × " + stack.getDisplayName());
        }
    }

    private boolean canEditInterface() {
        return details != null && !details.isCraftable();
    }

    private void finishInterfaceEdit() {
        if (interfaceMultiplier == null || !interfaceMultiplier.isFocused()) return;
        interfaceMultiplier.setFocused(false);
        if (!canEditInterface() || pending || queuedRequest != null) return;
        try {
            String value = Long.toString(TerminalSession.positive(interfaceMultiplier.getText()));
            editError = "";
            if (value.equals(savedMultiplier)) return;
            String token = lastToken;
            command("resize", tag -> {
                tag.setString("token", token);
                tag.setString("count", value);
            });
        } catch (PatternRecipe.Failure failure) {
            editError = failure.code;
        }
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
        if (multiplier == null) {
            multiplier = new GuiTextField(mc.fontRenderer, 0, 0, 69, 16);
            multiplier.setMaxStringLength(19);
            multiplier.setText("1");
        }
        multiplier.xPosition = left + 45;
        multiplier.yPosition = row + 23;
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

    private void label(String value, int lx, int ly, int color, int maxWidth) {
        mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(value, Math.max(0, maxWidth)), lx, ly, color);
    }

    public boolean mouse() {
        int mx = Mouse.getEventX() * screenWidth / mc.displayWidth;
        int my = screenHeight - Mouse.getEventY() * screenHeight / mc.displayHeight - 1;
        if (Mouse.getEventButtonState()) return click(mx, my, Mouse.getEventButton());
        return inside(multiplier, mx, my);
    }

    public boolean click(int mx, int my, int button) {
        if (container instanceof ContainerInterfaceTerminal) {
            boolean inside = inside(interfaceMultiplier, mx, my);
            if (!inside) finishInterfaceEdit();
            else if (canEditInterface() && !pending && queuedRequest == null)
                interfaceMultiplier.mouseClicked(mx, my, button);
            return inside;
        }
        if (multiplier != null) multiplier.mouseClicked(mx, my, button);
        return inside(multiplier, mx, my);
    }

    private boolean inside(GuiTextField field, int mx, int my) {
        return field != null && mx >= field.xPosition
            && mx < field.xPosition + field.width
            && my >= field.yPosition
            && my < field.yPosition + field.height;
    }

    public boolean key(char typed, int key) {
        if (interfaceMultiplier != null && interfaceMultiplier.isFocused()) {
            if (key == Keyboard.KEY_ESCAPE) {
                interfaceMultiplier.setText(savedMultiplier);
                interfaceMultiplier.setFocused(false);
                editError = "";
            } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER || key == Keyboard.KEY_TAB)
                finishInterfaceEdit();
            else if (!pending && queuedRequest == null) {
                if (typed >= '0' && typed <= '9' || Character.isISOControl(typed))
                    interfaceMultiplier.textboxKeyTyped(typed, key);
                editError = "";
            }
            return true;
        }
        if (key == Keyboard.KEY_ESCAPE) {
            if (multiplier != null) multiplier.setFocused(false);
            return false;
        }
        if (multiplier != null && multiplier.isFocused()) {
            if (typed >= '0' && typed <= '9' || Character.isISOControl(typed)) multiplier.textboxKeyTyped(typed, key);
            return true;
        }
        return false;
    }

    public boolean covers(int bx, int by, int bw, int bh) {
        for (GuiButton button : nativeButtons) if (button.visible && bx < button.xPosition + button.width
            && bx + bw > button.xPosition
            && by < button.yPosition + button.height
            && by + bh > button.yPosition) return true;
        return false;
    }
}
