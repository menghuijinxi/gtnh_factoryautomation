package dev.gtnh.factoryautomation.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.blueprint.BlueprintSelection;
import dev.gtnh.factoryautomation.blueprint.BlueprintState;
import dev.gtnh.factoryautomation.blueprint.BlueprintSummary;
import dev.gtnh.factoryautomation.network.BlueprintNetwork;

@SideOnly(Side.CLIENT)
public final class GuiBlueprint extends GuiContainer {

    private static final int ALL_SECTION = 5;
    private final ContainerBlueprint container;
    private int section = ALL_SECTION;
    private int page;
    private GuiButton confirm;
    private GuiButton mode;
    private GuiButton place;
    private GuiButton focus;
    private GuiButton craft;
    private GuiButton fixed;
    private GuiButton operation;
    private GuiButton update;
    private GuiButton followRotation;
    private GuiButton confirmPlacement;
    private final GuiButton[] choices = new GuiButton[5];
    private Integer lockedRotation;

    public GuiBlueprint(ContainerBlueprint container) {
        super(container);
        this.container = container;
        xSize = container.settings ? 300 : 380;
        ySize = container.settings ? 326 : 286;
    }

    @Override
    public void initGui() {
        super.initGui();
        buttonList.clear();
        if (container.settings) {
            operation = new GuiButton(9, guiLeft + 15, guiTop + 38, xSize - 30, 20, "");
            buttonList.add(operation);
            mode = new GuiButton(0, guiLeft + 15, guiTop + 66, xSize - 30, 20, "");
            buttonList.add(mode);
            focus = new GuiButton(5, guiLeft + 15, guiTop + 94, 132, 20, "");
            buttonList.add(focus);
            buttonList.add(new GuiButton(1, guiLeft + 153, guiTop + 94, 132, 20, tr("reset")));
            fixed = new GuiButton(8, guiLeft + 15, guiTop + 122, 132, 20, "");
            buttonList.add(fixed);
            buttonList.add(new GuiButton(7, guiLeft + 153, guiTop + 122, 132, 20, tr("clear")));
            followRotation = new GuiButton(ContainerBlueprint.FOLLOW_ROTATION, guiLeft + 15, guiTop + 150, 132, 20, "");
            buttonList.add(followRotation);
            confirmPlacement = new GuiButton(
                ContainerBlueprint.CONFIRM_PLACEMENT,
                guiLeft + 153,
                guiTop + 150,
                132,
                20,
                "");
            buttonList.add(confirmPlacement);
            place = new GuiButton(4, guiLeft + 15, guiTop + 261, xSize - 30, 20, tr("place"));
            buttonList.add(place);
        } else {
            update = new GuiButton(
                ContainerBlueprint.UPDATE_BLUEPRINT,
                guiLeft + xSize - 112,
                guiTop + 10,
                100,
                18,
                tr("update"));
            update.visible = false;
            buttonList.add(update);
            buttonList.add(new GuiButton(10 + ALL_SECTION, guiLeft + 12, guiTop + 60, 36, 20, tr("section_5")));
            for (int i = 0; i < 5; i++) buttonList.add(
                new GuiButton(10 + i, guiLeft + 52 + i * 60, guiTop + 60, i == 4 ? 76 : 56, 20, tr("section_" + i)));
            for (int i = 0; i < choices.length; i++) {
                choices[i] = new GuiButton(30 + i, guiLeft + xSize - 32, guiTop + 87 + i * 22, 16, 16, "");
                buttonList.add(choices[i]);
            }
            buttonList.add(new GuiButton(22, guiLeft + 158, guiTop + 229, 66, 20, tr("select_all")));
            buttonList.add(new GuiButton(23, guiLeft + 230, guiTop + 229, 66, 20, tr("select_none")));
            buttonList.add(new GuiButton(24, guiLeft + 302, guiTop + 229, 66, 20, tr("select_invert")));
            buttonList.add(new GuiButton(20, guiLeft + 12, guiTop + 202, 32, 20, "<"));
            buttonList.add(new GuiButton(21, guiLeft + xSize - 44, guiTop + 202, 32, 20, ">"));
            confirm = new GuiButton(2, guiLeft + 12, guiTop + ySize - 28, 170, 20, tr("confirm"));
            buttonList.add(confirm);
            craft = new GuiButton(6, guiLeft + 12, guiTop + 229, 138, 20, tr("craft"));
            buttonList.add(craft);
        }
        buttonList.add(
            new GuiButton(
                3,
                guiLeft + (container.settings ? 15 : 198),
                guiTop + ySize - 28,
                container.settings ? xSize - 30 : 170,
                20,
                tr("cancel")));
    }

    public void receive(NBTTagCompound tag) {
        if (tag.getInteger("window") == container.windowId) {
            container.summary = tag;
            if (tag.hasKey("rotation", 3)) lockedRotation = tag.getInteger("rotation");
        }
    }

    public dev.gtnh.factoryautomation.upgrade.BlockPos projectionAnchor() {
        return removing() ? null : container.projectionAnchor();
    }

    private boolean removing() {
        return !container.settings && ("cut".equals(container.summary.getString("operation"))
            || "delete".equals(container.summary.getString("operation")));
    }

    public int projectionRotation(int current) {
        if (container.settings) return current;
        if (lockedRotation == null) lockedRotation = current;
        return lockedRotation;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id >= 10 && button.id <= 10 + ALL_SECTION) {
            section = button.id - 10;
            page = 0;
        } else if (button.id == 20 || button.id == 21) {
            int pages = Math.max(1, (rows().size() + 4) / 5);
            page = Math.floorMod(page + (button.id == 20 ? -1 : 1), pages);
        } else if (button.id >= 22 && button.id <= 24) {
            if (section != 3) BlueprintNetwork.select(
                container.windowId,
                button.id == 24 ? BlueprintSelection.INVERT_CATEGORY : -1,
                section == ALL_SECTION ? -1 : section == 4 ? 1 : section == 0 ? 0 : section == 1 ? 2 : 3,
                button.id == 22);
        } else if (button.id >= 30 && button.id < 35) {
            List<NBTTagCompound> rows = rows();
            int index = page * 5 + button.id - 30;
            if (index < rows.size()) {
                NBTTagCompound row = rows.get(index);
                if (row.getBoolean("selectable")) BlueprintNetwork
                    .select(container.windowId, row.getInteger("selection"), -1, !row.getBoolean("checked"));
            }
        } else mc.playerController.sendEnchantPacket(container.windowId, button.id);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partial, int mouseX, int mouseY) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xF0202B34);
        drawRect(guiLeft + 8, guiTop + 8, guiLeft + xSize - 8, guiTop + 29, 0xFF101B24);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1, 1, 1, 1);
        NBTTagCompound summary = container.summary;
        if (container.settings) {
            operation.displayString = tr("operation_" + summary.getString("operation"));
            mode.displayString = tr(summary.getBoolean("region") ? "mode_region" : "mode_machine");
            focus.displayString = tr(summary.getBoolean("focus") ? "focus_on" : "focus_off");
            focus.enabled = summary.getBoolean("followRotation");
            place.enabled = summary.getBoolean("saved");
            fixed.enabled = summary.getBoolean("saved") && "copy".equals(summary.getString("operation"));
            fixed.displayString = tr(summary.getBoolean("fixed") ? "fixed_on" : "fixed_off");
            followRotation.displayString = tr(
                summary.getBoolean("followRotation") ? "rotation_follow_on" : "rotation_follow_off");
            confirmPlacement.displayString = tr(
                summary.getBoolean("confirmPlacement") ? "confirmation_on" : "confirmation_off");
        } else {
            update.visible = !removing() && summary.getBoolean("canUpdateBlueprint");
            update.enabled = update.visible;
            confirm.enabled = summary.getBoolean("ready");
            confirm.displayString = tr(
                removing() ? "confirm_" + summary.getString("operation")
                    : summary.getInteger("missing") > 0 ? "confirm_partial" : "confirm");
            craft.enabled = !removing() && summary.getInteger("missing") > 0;
            craft.visible = !removing();
            for (Object entry : buttonList) if (entry instanceof GuiButton button && button.id == 10)
                button.displayString = tr(removing() ? "removal_blocks" : "section_0");
            List<NBTTagCompound> rows = rows();
            page = Math.min(page, Math.max(0, (rows.size() - 1) / 5));
            for (int i = 0; i < choices.length; i++) {
                int index = page * 5 + i;
                choices[i].visible = index < rows.size() && rows.get(index)
                    .getBoolean("selectable");
                if (choices[i].visible) choices[i].displayString = rows.get(index)
                    .getBoolean("checked") ? "✓" : "";
            }
            for (Object entry : buttonList) if (entry instanceof GuiButton button && button.id >= 22 && button.id <= 24)
                button.enabled = section != 3;
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        fontRendererObj.drawString(
            tr(
                container.settings ? "settings"
                    : removing() ? "title_" + container.summary.getString("operation") : "title"),
            14,
            14,
            0xE6F4FF);
        NBTTagCompound summary = container.summary;
        if (container.settings) {
            fontRendererObj
                .drawSplitString(tr("operation_hint_" + summary.getString("operation")), 15, 178, xSize - 30, 0xBCD7E6);
            fontRendererObj.drawSplitString(tr("keys"), 15, 233, xSize - 30, 0x65D8BE);
            int localX = mouseX - guiLeft, localY = mouseY - guiTop;
            if (localX >= 15 && localX < 147 && localY >= 150 && localY < 170) drawHoveringText(
                fontRendererObj.listFormattedStringToWidth(tr("rotation_follow_hint"), xSize - 40),
                localX,
                localY,
                fontRendererObj);
            if (localX >= 153 && localX < 285 && localY >= 150 && localY < 170) drawHoveringText(
                fontRendererObj.listFormattedStringToWidth(tr("confirmation_hint"), xSize - 40),
                localX,
                localY,
                fontRendererObj);
            return;
        }
        fontRendererObj.drawString(
            fontRendererObj.trimStringToWidth(StatCollector.translateToLocal(summary.getString("name")), xSize - 24),
            12,
            34,
            0x65D8BE);
        fontRendererObj.drawString(
            StatCollector.translateToLocalFormatted(
                "factoryautomation.blueprint.counts",
                summary.getInteger("kept"),
                summary.getInteger("removed"),
                summary.getInteger("replaced"),
                summary.getInteger("added")),
            12,
            46,
            0xD6E5F0);
        List<NBTTagCompound> rows = rows();
        if (summary.hasKey("failure", 10) && rows.isEmpty()) {
            fontRendererObj.drawSplitString(BlueprintSummary.failureTitle(summary), 12, 87, xSize - 24, 0xFFCB8A);
            fontRendererObj.drawSplitString(BlueprintSummary.failureReason(summary), 12, 123, xSize - 24, 0xE6F4FF);
        }
        int pages = Math.max(1, (rows.size() + 4) / 5);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < 5 && page * 5 + i < rows.size(); i++) {
            NBTTagCompound row = rows.get(page * 5 + i);
            ItemStack item = BlueprintState.readItem(row.getCompoundTag("item"));
            ItemStack target = row.hasKey("target") ? BlueprintState.readItem(row.getCompoundTag("target")) : null;
            int y = 87 + i * 22;
            if (item != null)
                itemRender.renderItemAndEffectIntoGUI(fontRendererObj, mc.getTextureManager(), item, 14, y);
            String name = item == null ? tr("clear_positions") : item.getDisplayName();
            if (row.getBoolean("air")) name = tr("clear_positions") + ": " + name;
            if (target != null) name += " → " + target.getDisplayName();
            fontRendererObj.drawString(fontRendererObj.trimStringToWidth(name, xSize - 140), 36, y + 4, 0xE6F4FF);
            String amount = row.getBoolean("selectable") && !row.getBoolean("checked") ? tr("excluded")
                : row.getBoolean("air") ? "×" + row.getInteger("positions")
                    : !removing() && materialsSection() ? row.getInteger("available") + "/" + row.getInteger("count")
                        : "×" + row.getInteger("count");
            fontRendererObj.drawString(
                amount,
                xSize - 100,
                y + 4,
                !removing() && materialsSection() && row.getInteger("available") < row.getInteger("count") ? 0xFF8888
                    : 0x65D8BE);
        }
        String status = summary.getString("status");
        String hint = status.isEmpty() ? summary.getInteger("missing") > 0
            ? StatCollector
                .translateToLocalFormatted("factoryautomation.blueprint.missing_count", summary.getInteger("missing"))
            : tr(removing() ? "removal_hint" : "sufficient") : BlueprintSummary.errorText(summary);
        fontRendererObj.drawString(
            fontRendererObj.trimStringToWidth(hint, xSize - 100),
            48,
            207,
            summary.getBoolean("ready") && summary.getInteger("missing") == 0 ? 0x65D8BE : 0xFFCB8A);
        fontRendererObj.drawString((page + 1) + "/" + pages, xSize - 82, 207, 0xBCD7E6);
        String craftStatus = summary.getString("craftStatus");
        int localX = mouseX - guiLeft, localY = mouseY - guiTop;
        if (update.visible && localX >= xSize - 112 && localX < xSize - 12 && localY >= 10 && localY < 28)
            drawHoveringText(
                fontRendererObj.listFormattedStringToWidth(tr("update_hint"), xSize - 40),
                localX,
                localY,
                fontRendererObj);
        if (!removing() && localX >= 12 && localX < 150 && localY >= 229 && localY < 249) {
            List<String> details = new ArrayList<>(
                fontRendererObj.listFormattedStringToWidth(tr("craft_hint"), xSize - 40));
            if (!craftStatus.isEmpty()) details.add(tr("craft_" + craftStatus));
            drawHoveringText(details, localX, localY, fontRendererObj);
        }
        if (!status.isEmpty() && localX >= 12 && localX < xSize - 12 && localY >= 202 && localY < 222) {
            List<String> details = new ArrayList<>();
            details.add(BlueprintSummary.failureTitle(summary));
            details.addAll(
                fontRendererObj.listFormattedStringToWidth(BlueprintSummary.failureReason(summary), xSize - 40));
            if (mc.gameSettings.advancedItemTooltips && summary.hasKey("failure", 10)) {
                NBTTagCompound failure = summary.getCompoundTag("failure");
                details.add(failure.getString("block") + "@" + failure.getInteger("meta"));
                details.add(failure.getString("implementation"));
                details.add(failure.getString("tile"));
                if (failure.hasKey("machine")) details.add(failure.getString("machine"));
            }
            drawHoveringText(details, localX, localY, fontRendererObj);
        }
        if (localX >= 12 && localX < xSize - 36 && localY >= 87 && localY < 197) {
            int index = page * 5 + (localY - 87) / 22;
            if (index < rows.size()) {
                NBTTagCompound row = rows.get(index);
                ItemStack item = BlueprintState.readItem(row.getCompoundTag("item"));
                List<String> tooltip = item == null ? new ArrayList<>()
                    : new ArrayList<>(item.getTooltip(mc.thePlayer, mc.gameSettings.advancedItemTooltips));
                if (row.getBoolean("selectable")) tooltip.add(
                    StatCollector.translateToLocalFormatted(
                        "factoryautomation.blueprint.selection_hint",
                        row.getInteger("positions")));
                if (row.hasKey("target")) tooltip.add(
                    "→ " + BlueprintState.readItem(row.getCompoundTag("target"))
                        .getDisplayName());
                drawHoveringText(tooltip, localX, localY, fontRendererObj);
            }
        }
    }

    private List<NBTTagCompound> rows() {
        List<NBTTagCompound> rows = new ArrayList<>();
        NBTTagList list = container.summary.getTagList("rows", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound row = list.getCompoundTagAt(i);
            int kind = row.getInteger("kind");
            if (kind == section || section == ALL_SECTION && (kind == 0 || kind == 4)) rows.add(row);
        }
        return rows;
    }

    private boolean materialsSection() {
        return section == ALL_SECTION || section == 0 || section == 4;
    }

    private static String tr(String key) {
        return StatCollector.translateToLocal("factoryautomation.blueprint." + key);
    }
}
