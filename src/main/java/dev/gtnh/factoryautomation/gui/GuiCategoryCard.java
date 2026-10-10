package dev.gtnh.factoryautomation.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.util.StatCollector;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.ae.ItemCategory;

@SideOnly(Side.CLIENT)
public final class GuiCategoryCard extends GuiContainer {

    private static final int PAGE_SIZE = 10;
    private final ContainerCategoryCard container;
    private int page;

    public GuiCategoryCard(ContainerCategoryCard container) {
        super(container);
        this.container = container;
        xSize = 310;
        ySize = 238;
    }

    @Override
    public void initGui() {
        super.initGui();
        createButtons();
    }

    void createButtons() {
        buttonList.clear();
        for (int i = 0; i < ItemCategory.SELECTABLE.size(); i++) {
            int position = i % PAGE_SIZE;
            buttonList.add(
                new GuiButton(
                    ItemCategory.SELECTABLE.get(i)
                        .ordinal(),
                    guiLeft + 16 + (position % 2) * 142,
                    guiTop + 56 + (position / 2) * 22,
                    136,
                    20,
                    ""));
        }
        addButton(ContainerCategoryCard.CLEAR, 16, 190, 90, "clear");
        addButton(200, 16, 214, 65, "previous");
        addButton(ContainerCategoryCard.CLOSE, 110, 214, 90, "done");
        addButton(201, 229, 214, 65, "next");
        updateCategoryButtons();
    }

    private void addButton(int id, int x, int y, int width, String key) {
        GuiButton button = new GuiButton(id, guiLeft + x, guiTop + y, width, 20, text(key));
        if (id == 200 || id == 201) button.enabled = pageCount() > 1;
        buttonList.add(button);
    }

    private static int pageCount() {
        return (ItemCategory.SELECTABLE.size() + PAGE_SIZE - 1) / PAGE_SIZE;
    }

    private static String text(String key) {
        return StatCollector.translateToLocal("factoryautomation.categories." + key);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        updateCategoryButtons();
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void updateCategoryButtons() {
        int position = 0;
        for (Object object : buttonList) {
            GuiButton button = (GuiButton) object;
            if (button.id < ItemCategory.values().length) {
                button.visible = position++ / PAGE_SIZE == page;
                ItemCategory category = ItemCategory.values()[button.id];
                boolean selected = (container.selected() & category.bit()) != 0;
                button.displayString = (selected ? "\u00a7a[x] " : "[ ] ")
                    + StatCollector.translateToLocal(category.translationKey());
            }
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (!button.enabled) return;
        if (button.id == 200 || button.id == 201) {
            page = (page + (button.id == 200 ? -1 : 1) + pageCount()) % pageCount();
            // GuiScreen is still iterating buttonList during this callback. Keep its order and
            // size stable so the newly visible page cannot handle the same click a second time.
            updateCategoryButtons();
        } else mc.playerController.sendEnchantPacket(container.windowId, button.id);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xFF14252B);
        drawRect(guiLeft + 2, guiTop + 2, guiLeft + xSize - 2, guiTop + ySize - 2, 0xFF24383D);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        fontRendererObj.drawString(text("title"), 16, 14, 0x76E1BC);
        fontRendererObj.drawString(text("help"), 16, 32, 0xD3E1E5);
        fontRendererObj.drawString(
            StatCollector.translateToLocalFormatted(
                "factoryautomation.categories.count",
                Integer.bitCount(container.selected())),
            16,
            45,
            0xA7C7CE);
        if (container.selected() == 0) fontRendererObj.drawString(text("empty"), 16, 174, 0xFFBD69);
        else fontRendererObj.drawString(text("saved"), 16, 174, 0x76E1BC);
        String pageLabel = StatCollector
            .translateToLocalFormatted("factoryautomation.categories.page", page + 1, pageCount());
        fontRendererObj.drawString(pageLabel, 294 - fontRendererObj.getStringWidth(pageLabel), 196, 0xA7C7CE);
    }
}
