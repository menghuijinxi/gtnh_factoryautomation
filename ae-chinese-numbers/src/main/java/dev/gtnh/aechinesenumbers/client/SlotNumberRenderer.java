package dev.gtnh.aechinesenumbers.client;

import net.minecraft.client.gui.FontRenderer;

import org.lwjgl.opengl.GL11;

import appeng.api.config.TerminalFontSize;
import dev.gtnh.aechinesenumbers.NumberLayout;

public final class SlotNumberRenderer {

    private SlotNumberRenderer() {}

    public static void draw(int x, int y, String text, FontRenderer font, TerminalFontSize fontSize, int color,
        boolean outlined, boolean alignBottom) {
        int width = font.getStringWidth(text);
        float scale = NumberLayout.scale(width, fontSize == TerminalFontSize.SMALL, outlined);
        float drawX = (x + 16f) / scale - width - 1;
        float drawY = alignBottom ? (y + 16f) / scale - font.FONT_HEIGHT - 1 : y / scale + 1;
        GL11.glPushMatrix();
        try {
            GL11.glScalef(scale, scale, scale);
            if (outlined) {
                font.drawString(text, (int) drawX + 1, (int) drawY, 0);
                font.drawString(text, (int) drawX - 1, (int) drawY, 0);
                font.drawString(text, (int) drawX, (int) drawY + 1, 0);
                font.drawString(text, (int) drawX, (int) drawY - 1, 0);
                font.drawString(text, (int) drawX, (int) drawY, color);
            } else {
                font.drawStringWithShadow(text, (int) drawX, (int) drawY, color);
            }
        } finally {
            GL11.glPopMatrix();
        }
    }
}
