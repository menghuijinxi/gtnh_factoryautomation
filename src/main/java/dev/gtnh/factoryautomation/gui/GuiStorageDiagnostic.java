package dev.gtnh.factoryautomation.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.ae.diagnostic.StorageDiagnostics;
import dev.gtnh.factoryautomation.client.StorageDiagnosticHighlight;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

@SideOnly(Side.CLIENT)
public final class GuiStorageDiagnostic extends GuiContainer {

    private final GuiButton[] highlights = new GuiButton[StorageDiagnostics.PAGE_SIZE];
    private NBTTagCompound snapshot;
    private GuiButton previous;
    private GuiButton next;
    private GuiButton all;

    public GuiStorageDiagnostic(BlockPos origin) {
        super(new ContainerStorageDiagnostic(null, origin));
        xSize = 360;
        ySize = 282;
    }

    public static String text(String key, Object... arguments) {
        return StatCollector.translateToLocalFormatted("factoryautomation.diagnostic." + key, arguments);
    }

    public void receive(NBTTagCompound tag) {
        if (tag == null || tag.getInteger("window") != inventorySlots.windowId) return;
        snapshot = tag;
        refreshButtons();
    }

    @Override
    public void initGui() {
        super.initGui();
        for (int i = 0; i < highlights.length; i++) {
            highlights[i] = new GuiButton(10 + i, guiLeft + 280, guiTop + 52 + i * 34, 68, 20, text("highlight_group"));
            buttonList.add(highlights[i]);
        }
        previous = new GuiButton(1, guiLeft + 12, guiTop + 222, 25, 20, "<");
        next = new GuiButton(2, guiLeft + 323, guiTop + 222, 25, 20, ">");
        all = new GuiButton(3, guiLeft + 12, guiTop + 249, 112, 20, text("highlight_all"));
        buttonList.add(previous);
        buttonList.add(next);
        buttonList.add(all);
        buttonList.add(new GuiButton(0, guiLeft + 128, guiTop + 249, 108, 20, text("refresh")));
        buttonList.add(new GuiButton(4, guiLeft + 240, guiTop + 249, 108, 20, text("close")));
        refreshButtons();
    }

    private void refreshButtons() {
        if (previous == null) return;
        NBTTagList rows = rows();
        for (int i = 0; i < highlights.length; i++) highlights[i].visible = i < rows.tagCount();
        previous.enabled = snapshot != null && snapshot.getInteger("page") > 0;
        next.enabled = snapshot != null && snapshot.getInteger("page") + 1 < snapshot.getInteger("pages");
        all.enabled = snapshot != null && snapshot.getInteger("count") > 0;
    }

    private NBTTagList rows() {
        return snapshot == null ? new NBTTagList() : snapshot.getTagList("rows", 10);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (!button.enabled) return;
        if (button.id >= 10 && button.id < 10 + rows().tagCount()) {
            StorageDiagnosticHighlight.highlight(
                mc.thePlayer,
                rows().getCompoundTagAt(button.id - 10)
                    .getTagList("members", 10));
            mc.thePlayer.closeScreen();
        } else if (button.id == 3 && snapshot != null) {
            StorageDiagnosticHighlight.highlight(mc.thePlayer, snapshot.getTagList("all", 10));
            mc.thePlayer.closeScreen();
        } else if (button.id == 4) mc.thePlayer.closeScreen();
        else if (button.id <= 2) mc.playerController.sendEnchantPacket(inventorySlots.windowId, button.id);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xf0202c34);
        drawRect(guiLeft + 6, guiTop + 6, guiLeft + xSize - 6, guiTop + 25, 0xff111c24);
        for (int i = 0; i < rows().tagCount(); i++) {
            int y = guiTop + 48 + i * 34;
            drawRect(guiLeft + 10, y, guiLeft + xSize - 10, y + 32, 0x403a535c);
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        fontRendererObj.drawString(text("title"), 12, 11, 0xe0eef3);
        if (snapshot == null) {
            fontRendererObj.drawString(text("loading"), 12, 32, 0xe0eef3);
            return;
        }
        String error = snapshot.getString("error");
        if (!error.isEmpty()) fontRendererObj.drawSplitString(text("error." + error), 12, 32, 332, 0xffb965);
        else fontRendererObj.drawString(
            text("summary", snapshot.getInteger("grids"), snapshot.getInteger("buses"), snapshot.getInteger("groups")),
            12,
            32,
            0x74d6c1);
        NBTTagList rows = rows();
        for (int i = 0; i < rows.tagCount(); i++) {
            NBTTagCompound row = rows.getCompoundTagAt(i);
            int y = 52 + i * 34;
            String name = text(
                (row.getBoolean("wireless") ? "wireless_" : "") + (row.getBoolean("fluid") ? "fluid" : "item"));
            fontRendererObj.drawString(
                fontRendererObj.trimStringToWidth(
                    text("row", row.getInteger("group"), name, text("reason." + row.getString("reason"))),
                    258),
                14,
                y,
                0xffb965);
            String side = text(
                "direction." + ForgeDirection.getOrientation(row.getInteger("side"))
                    .name()
                    .toLowerCase(java.util.Locale.ROOT));
            fontRendererObj.drawString(
                fontRendererObj.trimStringToWidth(text("position", position(row), side), 258),
                14,
                y + 10,
                0xe0eef3);
            fontRendererObj.drawString(
                text("target", row.getInteger("targetX"), row.getInteger("targetY"), row.getInteger("targetZ")),
                14,
                y + 20,
                0xaebcc5);
        }
        if (snapshot.getInteger("count") == 0 && error.isEmpty()) {
            fontRendererObj.drawSplitString(text("none"), 12, 65, 332, 0xe0eef3);
        }
        fontRendererObj.drawSplitString(text("caution"), 12, 202, 332, 0xaebcc5);
        if (snapshot.getBoolean("limited") || snapshot.getInteger("skipped") > 0)
            fontRendererObj.drawString(text("incomplete", snapshot.getInteger("skipped")), 42, 227, 0xffb965);
        else drawCenteredString(
            fontRendererObj,
            (snapshot.getInteger("page") + 1) + " / " + snapshot.getInteger("pages"),
            xSize / 2,
            227,
            0xe0eef3);
        for (int i = 0; i < rows.tagCount(); i++) {
            int x = mouseX - guiLeft;
            int y = mouseY - guiTop;
            if (x < 12 || x >= 276 || y < 50 + i * 34 || y >= 82 + i * 34) continue;
            List<String> details = new ArrayList<>();
            details.add(position(rows.getCompoundTagAt(i)));
            details.add(
                text(
                    "reason." + rows.getCompoundTagAt(i)
                        .getString("reason")));
            details.add(text("group_members"));
            NBTTagList members = rows.getCompoundTagAt(i)
                .getTagList("members", 10);
            for (int j = 0; j < Math.min(16, members.tagCount()); j++)
                details.add(position(members.getCompoundTagAt(j)));
            if (members.tagCount() > 16) details.add(text("more", members.tagCount() - 16));
            drawHoveringText(details, x, y, fontRendererObj);
        }
    }

    private static String position(NBTTagCompound row) {
        return text("coordinate", row.getInteger("dim"), row.getInteger("x"), row.getInteger("y"), row.getInteger("z"));
    }
}
