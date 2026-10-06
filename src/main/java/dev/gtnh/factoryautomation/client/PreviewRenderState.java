package dev.gtnh.factoryautomation.client;

import net.minecraft.client.renderer.OpenGlHelper;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Preserve texture units and vertex arrays as well as enables before returning to the hand/HUD renderer. */
@SideOnly(Side.CLIENT)
final class PreviewRenderState implements AutoCloseable {

    private final int textureUnit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
    private final int clientTextureUnit = GL11.glGetInteger(GL13.GL_CLIENT_ACTIVE_TEXTURE);
    private final int matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
    private final boolean texture;
    private final boolean lightmap;

    PreviewRenderState() {
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        texture = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        lightmap = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(textureUnit);
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_CURRENT_BIT
                | GL11.GL_LINE_BIT
                | GL11.GL_TEXTURE_BIT
                | GL11.GL_LIGHTING_BIT
                | GL11.GL_TRANSFORM_BIT
                | GL11.GL_POLYGON_BIT);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    void disableTextures() {
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
    }

    @Override
    public void close() {
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPopMatrix();
        GL11.glPopClientAttrib();
        GL11.glPopAttrib();
        // Explicitly restore each unit: GL_ENABLE_BIT alone is insufficient for tracked multitexture state.
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        restoreTexture(lightmap);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        restoreTexture(texture);
        OpenGlHelper.setActiveTexture(textureUnit);
        OpenGlHelper.setClientActiveTexture(clientTextureUnit);
        GL11.glMatrixMode(matrixMode);
    }

    private static void restoreTexture(boolean enabled) {
        if (enabled) GL11.glEnable(GL11.GL_TEXTURE_2D);
        else GL11.glDisable(GL11.GL_TEXTURE_2D);
    }
}
