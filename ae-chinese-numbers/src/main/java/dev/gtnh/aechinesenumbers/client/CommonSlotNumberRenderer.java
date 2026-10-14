package dev.gtnh.aechinesenumbers.client;

import net.minecraft.client.Minecraft;

import org.lwjgl.opengl.GL11;

/** Fits quantity overlays while preserving the caller's graphics state. No optional mod types. */
public final class CommonSlotNumberRenderer {

    private CommonSlotNumberRenderer() {}

    public static void draw(String text, int x, int y, int width, int height) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            SlotNumberRenderer.draw(
                x + width - 16,
                y + height - 16,
                text,
                Minecraft.getMinecraft().fontRenderer,
                false,
                0xFFFFFF,
                false,
                true);
        } finally {
            GL11.glPopAttrib();
        }
    }
}
