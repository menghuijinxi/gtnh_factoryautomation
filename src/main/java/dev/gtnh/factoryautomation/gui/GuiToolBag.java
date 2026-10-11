package dev.gtnh.factoryautomation.gui;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.util.StatCollector;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public final class GuiToolBag extends GuiContainer {

    public GuiToolBag(ContainerToolBag container) {
        super(container);
        xSize = 176;
        ySize = 240;
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xFF101B20);
        drawRect(guiLeft + 2, guiTop + 2, guiLeft + xSize - 2, guiTop + ySize - 2, 0xFF293A40);
        for (Object entry : inventorySlots.inventorySlots) {
            net.minecraft.inventory.Slot slot = (net.minecraft.inventory.Slot) entry;
            int x = guiLeft + slot.xDisplayPosition;
            int y = guiTop + slot.yDisplayPosition;
            drawRect(x - 1, y - 1, x + 17, y + 17, 0xFF0C1519);
            drawRect(x, y, x + 16, y + 16, 0xFF52656B);
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        fontRendererObj
            .drawString(StatCollector.translateToLocal("container.factoryautomation.tool_bag"), 8, 8, 0x76E1BC);
        fontRendererObj
            .drawString(StatCollector.translateToLocal("factoryautomation.tool_bag.storage_help"), 8, 136, 0xBDD0D6);
    }
}
