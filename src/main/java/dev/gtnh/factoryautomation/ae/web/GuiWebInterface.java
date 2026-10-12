package dev.gtnh.factoryautomation.ae.web;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;

import org.lwjgl.opengl.GL11;

public final class GuiWebInterface extends GuiContainer {

    private final TileWebInterface tile;

    public GuiWebInterface(TileWebInterface tile) {
        super(new ContainerWebInterface(tile));
        this.tile = tile;
        xSize = 250;
        ySize = 140;
    }

    @Override
    public void initGui() {
        super.initGui();
        buttonList.add(new GuiButton(0, guiLeft + 15, guiTop + 46, 220, 20, ""));
        buttonList.add(new GuiButton(1, guiLeft + 15, guiTop + 72, 220, 20, ""));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        mc.playerController.sendEnchantPacket(inventorySlots.windowId, button.id);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partial, int x, int y) {
        GL11.glColor4f(1, 1, 1, 1);
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xffdce4e6);
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            button.displayString = button.id == 0 ? "网页访问：" + (tile.enabled ? "已启用" : "已关闭")
                : "仅同团队访问：" + (tile.teamOnly ? "开启" : "关闭");
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int x, int y) {
        fontRendererObj.drawString("ME 网页接口", 15, 14, 0x24343e);
        fontRendererObj.drawString("使用背包侧栏的网页账号按钮打开网站", 15, 30, 0x586970);
        fontRendererObj.drawString("关闭团队限制后仍会检查 AE 网络权限", 15, 108, 0x586970);
    }
}
