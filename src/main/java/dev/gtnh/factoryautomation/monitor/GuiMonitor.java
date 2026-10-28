package dev.gtnh.factoryautomation.monitor;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public final class GuiMonitor extends GuiContainer {

    private static final String[] FILTERS = { "all", "running", "idle", "disabled", "shutdown", "dormant", "unknown" };
    private static final String[] STATES = { "全部状态", "运行中", "待机", "已关闭", "故障停机", "休眠", "未提供" };
    private NBTTagCompound snapshot;
    private GuiTextField search;
    private String query = "", token = "", selected = "";
    private long sequence, epoch = -1;
    private int tab, page, filter, range, resource = -1, debounce, detailScroll;
    private boolean fluid, personal, dimension;
    private GuiButton mode, kind, owner, dimensionButton;

    public GuiMonitor() {
        super(new MonitorContainer(null));
    }

    @Override
    public void initGui() {
        xSize = Math.min(590, width - 12);
        ySize = Math.min(330, height - 12);
        super.initGui();
        Keyboard.enableRepeatEvents(true);
        buttonList.clear();
        buttonList.add(new GuiButton(0, guiLeft + 10, guiTop + 28, 76, 20, "机器目录"));
        buttonList.add(new GuiButton(1, guiLeft + 89, guiTop + 28, 76, 20, "生产统计"));
        kind = new GuiButton(5, guiLeft + 168, guiTop + 28, 58, 20, fluid ? "流体" : "物品");
        owner = new GuiButton(6, guiLeft + 229, guiTop + 28, 82, 20, personal ? "个人历史" : "当前范围");
        buttonList.add(kind);
        buttonList.add(owner);
        search = new GuiTextField(fontRendererObj, guiLeft + 11, guiTop + 57, Math.max(80, xSize - 316), 16);
        search.setMaxStringLength(128);
        search.setText(query);
        mode = new GuiButton(4, guiLeft + xSize - 298, guiTop + 54, 100, 20, modeText());
        dimensionButton = new GuiButton(7, guiLeft + xSize - 194, guiTop + 54, 83, 20, dimension ? "当前维度" : "全部维度");
        buttonList.add(mode);
        buttonList.add(dimensionButton);
        buttonList.add(new GuiButton(8, guiLeft + xSize - 107, guiTop + 54, 44, 20, "刷新"));
        buttonList.add(new GuiButton(9, guiLeft + xSize - 59, guiTop + 54, 49, 20, "关闭"));
        buttonList.add(new GuiButton(2, guiLeft + 10, guiTop + ySize - 27, 35, 20, "<"));
        buttonList.add(new GuiButton(3, guiLeft + xSize - 225, guiTop + ySize - 27, 35, 20, ">"));
        updateButtons();
    }

    private String modeText() {
        if (tab == 0) return STATES[filter];
        int minutes = MonitorQuery.WINDOWS[range];
        return minutes == 0 ? "累计" : minutes < 60 ? minutes + " 分钟" : minutes / 60 + " 小时";
    }

    private void updateButtons() {
        if (mode == null) return;
        mode.displayString = modeText();
        kind.visible = tab == 1;
        dimensionButton.visible = tab == 0;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 9) {
            mc.thePlayer.closeScreen();
            return;
        }
        if (button.id == 0 || button.id == 1) {
            tab = button.id;
            page = 0;
            selected = "";
            resource = -1;
        }
        if (button.id == 2) page = Math.max(0, page - 1);
        if (button.id == 3 && snapshot != null) page = Math.min(snapshot.getInteger("pages") - 1, page + 1);
        if (button.id == 4) {
            if (tab == 0) filter = (filter + 1) % FILTERS.length;
            else range = (range + 1) % MonitorQuery.WINDOWS.length;
            page = 0;
        }
        if (button.id == 5) {
            fluid = !fluid;
            kind.displayString = fluid ? "流体" : "物品";
            page = 0;
            resource = -1;
        }
        if (button.id == 6) {
            personal = !personal;
            owner.displayString = personal ? "个人历史" : "当前范围";
            page = 0;
            selected = "";
            resource = -1;
        }
        if (button.id == 7) {
            dimension = !dimension;
            dimensionButton.displayString = dimension ? "当前维度" : "全部维度";
            page = 0;
        }
        detailScroll = 0;
        if (button.id == 0 || button.id == 1 || button.id == 5 || button.id == 6) snapshot = null;
        updateButtons();
        send();
    }

    private void send() {
        if (token.isEmpty()) return;
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("windowId", inventorySlots.windowId);
        tag.setString("token", token);
        tag.setLong("request", ++sequence);
        tag.setBoolean("production", tab == 1);
        tag.setInteger("page", page);
        tag.setString("search", query);
        tag.setString("filter", FILTERS[filter]);
        tag.setInteger("range", MonitorQuery.WINDOWS[range]);
        tag.setString("selected", selected);
        tag.setInteger("resource", resource);
        tag.setBoolean("fluid", fluid);
        tag.setBoolean("personal", personal);
        tag.setInteger("dimension", dimension ? mc.thePlayer.dimension : Integer.MIN_VALUE);
        MonitorNetwork.query(tag);
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        search.updateCursorCounter();
        NBTTagCompound response = MonitorNetwork.received.getAndSet(null);
        if (response != null && response.getInteger("windowId") == inventorySlots.windowId
            && response.getLong("epoch") >= epoch
            && response.getLong("request") >= sequence
            && (token.isEmpty() || token.equals(response.getString("token")))) {
            if (epoch >= 0 && response.getLong("epoch") > epoch) {
                selected = "";
                resource = -1;
                detailScroll = 0;
            }
            epoch = response.getLong("epoch");
            token = response.getString("token");
            snapshot = response;
            page = response.getInteger("page");
        }
        if (debounce > 0 && --debounce == 0) send();
    }

    @Override
    protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            mc.thePlayer.closeScreen();
            return;
        }
        if (search.textboxKeyTyped(character, key)) {
            query = search.getText();
            page = 0;
            debounce = 6;
            return;
        }
        if (!search.isFocused()) super.keyTyped(character, key);
    }

    private int rowHeight() {
        return Math.max(16, (ySize - 125) / MonitorQuery.PAGE_SIZE);
    }

    private NBTTagList rows() {
        return snapshot == null ? new NBTTagList() : snapshot.getTagList("rows", 10);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        search.mouseClicked(x, y, button);
        super.mouseClicked(x, y, button);
        int row = (y - guiTop - 91) / rowHeight();
        if (button == 0 && x >= guiLeft + 10
            && x < guiLeft + xSize - 190
            && y >= guiTop + 91
            && row >= 0
            && row < rows().tagCount()) {
            NBTTagCompound entry = rows().getCompoundTagAt(row);
            if (tab == 0) selected = entry.getString("id");
            else resource = entry.getInteger("resource");
            detailScroll = 0;
            send();
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) detailScroll = Math.max(0, Math.min(32, detailScroll + (wheel < 0 ? 1 : -1)));
    }

    @Override
    public void onGuiClosed() {
        super.onGuiClosed();
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float ticks) {
        super.drawScreen(mouseX, mouseY, ticks);
        search.drawTextBox();
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float ticks, int mouseX, int mouseY) {
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xff18232c);
        drawRect(guiLeft + 6, guiTop + 6, guiLeft + xSize - 6, guiTop + 24, 0xff10191f);
        drawRect(guiLeft + xSize - 184, guiTop + 80, guiLeft + xSize - 8, guiTop + ySize - 8, 0xff101b23);
        for (int i = 0; i < rows().tagCount(); i++) {
            NBTTagCompound row = rows().getCompoundTagAt(i);
            boolean active = tab == 0 ? selected.equals(row.getString("id")) : resource == row.getInteger("resource");
            int y = guiTop + 91 + i * rowHeight();
            drawRect(guiLeft + 9, y, guiLeft + xSize - 190, y + rowHeight() - 1, active ? 0xff315650 : 0xff23343e);
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        fontRendererObj.drawString("工厂监视电脑", 11, 11, 0xe5f2ef);
        if (tab == 1) {
            fontRendererObj.drawString("GT 标准加工 · 首版", 120, 11, 0xb3c5cb);
            fontRendererObj.drawString("库存未覆盖", xSize - 225, 11, 0xffbc73);
        }
        String scope = snapshot == null ? "正在读取" : snapshot.getString("scope");
        fontRendererObj.drawString(scope, xSize - 110, 11, 0x79d9bd);
        if (snapshot == null) return;
        String error = snapshot.getString("error");
        if (!error.isEmpty()) {
            fontRendererObj.drawString(error, 12, 80, 0xffb56a);
            return;
        }
        fontRendererObj.drawString(tab == 0 ? "名称 / 状态 / 位置" : "名称 / 生产 / 消耗", 12, 80, 0xb3c5cb);
        NBTTagList rows = rows();
        List<String> hovered = null;
        int available = xSize - 227;
        for (int i = 0; i < rows.tagCount(); i++) {
            NBTTagCompound row = rows.getCompoundTagAt(i);
            int y = 92 + i * rowHeight();
            ItemStack icon = ItemStack.loadItemStackFromNBT(row.getCompoundTag("icon"));
            if (icon != null) {
                RenderHelper.enableGUIStandardItemLighting();
                itemRender.renderItemAndEffectIntoGUI(fontRendererObj, mc.getTextureManager(), icon, 11, y);
                RenderHelper.disableStandardItemLighting();
            }
            String name = row.getString("name");
            if (icon != null) name = icon.getDisplayName();
            fontRendererObj.drawString(
                fontRendererObj.trimStringToWidth(name, rowHeight() < 20 ? available - 76 : available),
                31,
                y + 1,
                0xe0ebee);
            String summary = tab == 0
                ? state(row.getString("state")) + " · "
                    + row.getInteger("dim")
                    + ": "
                    + row.getInteger("x")
                    + ", "
                    + row.getInteger("y")
                    + ", "
                    + row.getInteger("z")
                : "+" + shortNumber(row.getString("produced")) + " / −" + shortNumber(row.getString("consumed"));
            if (rowHeight() >= 20)
                fontRendererObj.drawString(fontRendererObj.trimStringToWidth(summary, available), 31, y + 11, 0x8dc4b6);
            else fontRendererObj.drawString(
                fontRendererObj.trimStringToWidth(tab == 0 ? state(row.getString("state")) : summary, 65),
                xSize - 260,
                y + 1,
                0x8dc4b6);
            if (mouseX - guiLeft >= 10 && mouseX - guiLeft < xSize - 190
                && mouseY - guiTop >= y
                && mouseY - guiTop < y + rowHeight()) {
                List<String> hover = new ArrayList<>();
                hover.add(name);
                hover.add(summary);
                if (tab == 1) {
                    hover.add("生产：" + row.getString("produced") + (fluid ? " mB" : " 个"));
                    hover.add("消耗：" + row.getString("consumed") + (fluid ? " mB" : " 个"));
                    hover.add("平均 / 分钟：+" + rate(row.getString("produced")) + " / −" + rate(row.getString("consumed")));
                    hover.add("现存：未覆盖");
                }
                hovered = hover;
            }
        }
        fontRendererObj.drawString(
            (page + 1) + " / "
                + Math.max(1, snapshot.getInteger("pages"))
                + " · "
                + snapshot.getInteger("total")
                + " 项",
            52,
            ySize - 21,
            0xc0d5da);
        drawDetail();
        if (hovered != null) drawHoveringText(hovered, mouseX - guiLeft, mouseY - guiTop, fontRendererObj);
    }

    private void drawDetail() {
        int x = xSize - 176, maxWidth = 160;
        NBTTagCompound detail = snapshot.getCompoundTag("detail");
        if (detail.hasNoTags()) {
            fontRendererObj.drawSplitString(
                tab == 0 ? "选择一项查看详情"
                    : "选择材料查看数量与曲线\n\n已接入：GT 标准配方扣料和完成输出、ME 实际取料。\n\n特殊机器及其他模组尚未覆盖。\n库存：未覆盖。\n时间范围按完整分钟汇总。",
                x,
                89,
                maxWidth,
                0xb4c6cc);
            return;
        }
        fontRendererObj
            .drawString(fontRendererObj.trimStringToWidth(detail.getString("name"), maxWidth), x, 89, 0x85dabc);
        if (tab == 0) {
            fontRendererObj.drawString(state(detail.getString("state")), x, 104, 0xe0ebee);
            if (detail.getString("state")
                .equals("dormant")) {
                fontRendererObj.drawSplitString(
                    "区块未加载\n最近发现：" + new java.text.SimpleDateFormat("MM-dd HH:mm:ss")
                        .format(new java.util.Date(detail.getLong("seen"))),
                    x,
                    120,
                    maxWidth,
                    0xc2d0d5);
                return;
            }
            fontRendererObj.drawString(
                "进度 " + detail.getInteger("progress") + " / " + detail.getInteger("duration") + " t",
                x,
                118,
                0xc2d0d5);
            fontRendererObj
                .drawString("储能 " + shortNumber(Long.toString(detail.getLong("energy"))) + " EU", x, 131, 0xc2d0d5);
            NBTTagList info = detail.getTagList("info", 8);
            int y = 150;
            for (int i = detailScroll; i < info.tagCount() && y < ySize - 20; i++) {
                String text = info.getStringTagAt(i);
                List<?> wrapped = fontRendererObj.listFormattedStringToWidth(text, maxWidth);
                if (y + wrapped.size() * 10 > ySize - 12) break;
                fontRendererObj.drawSplitString(text, x, y, maxWidth, 0xb4c6cc);
                y += wrapped.size() * 10 + 3;
            }
        } else {
            fontRendererObj.drawString("生产 " + shortNumber(detail.getString("produced")), x, 106, 0x78d7ae);
            fontRendererObj.drawString("消耗 " + shortNumber(detail.getString("consumed")), x, 120, 0xffbc73);
            fontRendererObj.drawString(
                "净产 " + shortNumber(
                    new BigInteger(detail.getString("produced")).subtract(new BigInteger(detail.getString("consumed")))
                        .toString()),
                x,
                134,
                0xb4c6cc);
            long duration = snapshot.getLong("duration");
            fontRendererObj
                .drawString("统计 " + duration / 60000 + " 分 " + duration / 1000 % 60 + " 秒", x, 148, 0xb4c6cc);
            fontRendererObj.drawString("平均 +" + rate(detail.getString("produced")) + " / 分", x, 162, 0x78d7ae);
            fontRendererObj.drawString("平均 −" + rate(detail.getString("consumed")) + " / 分", x, 176, 0xffbc73);
            curve(detail.getTagList("curve", 10), x, 198, maxWidth, Math.max(18, ySize - 240));
            if (detail.getTagList("curve", 10)
                .tagCount() == 0) fontRendererObj.drawString("等待完整分钟数据", x + 5, 203, 0xb4c6cc);
            fontRendererObj.drawString("绿色生产 / 橙色消耗", x, ySize - 32, 0xb4c6cc);
            fontRendererObj.drawString("每点 " + detail.getLong("step") + " 分钟 · 完整分钟", x, ySize - 18, 0xb4c6cc);
        }
    }

    private void curve(NBTTagList points, int x, int y, int w, int h) {
        drawRect(x, y, x + w, y + h, 0xff091219);
        BigInteger max = BigInteger.ONE;
        for (int i = 0; i < points.tagCount(); i++) {
            NBTTagCompound p = points.getCompoundTagAt(i);
            max = max.max(new BigInteger(p.getString("produced")))
                .max(new BigInteger(p.getString("consumed")));
        }
        for (int i = 0; i < points.tagCount(); i++) {
            NBTTagCompound p = points.getCompoundTagAt(i);
            int left = x + i * w / Math.max(1, points.tagCount());
            int next = x + (i + 1) * w / Math.max(1, points.tagCount());
            int produced = new BigInteger(p.getString("produced")).multiply(BigInteger.valueOf(h))
                .divide(max)
                .intValue();
            int consumed = new BigInteger(p.getString("consumed")).multiply(BigInteger.valueOf(h))
                .divide(max)
                .intValue();
            drawRect(left, y + h - produced, Math.max(left + 1, (left + next) / 2), y + h, 0xff68caa1);
            drawRect(
                Math.max(left + 1, (left + next) / 2),
                y + h - consumed,
                Math.max(left + 2, next),
                y + h,
                0xffe9a85c);
        }
    }

    private String rate(String value) {
        long duration = snapshot.getLong("duration");
        return duration <= 0 ? "—"
            : new BigDecimal(value).multiply(BigDecimal.valueOf(60000))
                .divide(BigDecimal.valueOf(duration), 2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString();
    }

    private static String shortNumber(String value) {
        if (value.isEmpty()) return "0";
        BigDecimal number = new BigDecimal(value);
        String[] units = { "", "万", "亿", "兆", "京" };
        int unit = 0;
        while (number.abs()
            .compareTo(BigDecimal.valueOf(10000)) >= 0 && unit < units.length - 1) {
            number = number.movePointLeft(4);
            unit++;
        }
        return number.setScale(unit == 0 ? 0 : 2, RoundingMode.DOWN)
            .stripTrailingZeros()
            .toPlainString() + units[unit];
    }

    private static String state(String state) {
        for (int i = 1; i < FILTERS.length; i++) if (FILTERS[i].equals(state)) return STATES[i];
        return "未提供";
    }
}
