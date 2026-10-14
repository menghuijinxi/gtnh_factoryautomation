package dev.gtnh.factoryautomation.client;

import java.awt.image.BufferedImage;
import java.nio.IntBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.FluidStack;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL20;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Ordinary game rendering, including registered Forge IItemRenderer implementations. */
@SideOnly(Side.CLIENT)
final class NativePresentationRenderer {

    private static final RenderItem renderer = new RenderItem();

    static BufferedImage render(ItemStack item, FluidStack fluid) {
        return render(item, fluid, null);
    }

    static BufferedImage render(ItemStack item, FluidStack fluid, Runnable draw) {
        if (!OpenGlHelper.isFramebufferEnabled()) throw new IllegalStateException("framebuffer_unavailable");
        Minecraft mc = Minecraft.getMinecraft();
        int framebuffer = GL11.glGetInteger(36006);
        int program = OpenGlHelper.shadersSupported ? GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) : 0;
        Framebuffer target = null;
        IntBuffer pixels = BufferUtils.createIntBuffer(256 * 256);
        try (PreviewRenderState state = new PreviewRenderState()) {
            GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
            GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPushMatrix();
            try {
                if (OpenGlHelper.shadersSupported) OpenGlHelper.func_153161_d(0);
                GL11.glColorMask(true, true, true, true);
                GL11.glDepthMask(true);
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                target = new Framebuffer(256, 256, true);
                target.setFramebufferColor(0, 0, 0, 0);
                target.framebufferClear();
                target.bindFramebuffer(true);
                GL11.glMatrixMode(GL11.GL_PROJECTION);
                GL11.glLoadIdentity();
                GL11.glOrtho(0, 18, 18, 0, 1000, 3000);
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
                GL11.glLoadIdentity();
                GL11.glTranslatef(0, 0, -2000);
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                GL11.glEnable(GL11.GL_ALPHA_TEST);
                GL11.glEnable(GL11.GL_BLEND);
                OpenGlHelper.glBlendFunc(
                    GL11.GL_SRC_ALPHA,
                    GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE,
                    GL11.GL_ONE_MINUS_SRC_ALPHA);
                GL11.glColor4f(1, 1, 1, 1);
                if (draw != null) {
                    RenderHelper.disableStandardItemLighting();
                    draw.run();
                } else if (item != null) {
                    RenderHelper.enableGUIStandardItemLighting();
                    GL11.glEnable(GL12.GL_RESCALE_NORMAL);
                    renderer.renderItemAndEffectIntoGUI(mc.fontRenderer, mc.getTextureManager(), item, 1, 1);
                } else {
                    RenderHelper.disableStandardItemLighting();
                    drawFluid(mc, fluid);
                }
                GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
                GL11.glReadPixels(0, 0, 256, 256, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
            } finally {
                if (target != null) target.deleteFramebuffer();
                OpenGlHelper.func_153171_g(OpenGlHelper.field_153198_e, framebuffer);
                if (OpenGlHelper.shadersSupported) OpenGlHelper.func_153161_d(program);
                GL11.glMatrixMode(GL11.GL_PROJECTION);
                GL11.glPopMatrix();
                GL11.glPopClientAttrib();
                GL11.glPopAttrib();
            }
        }
        int[] values = new int[256 * 256];
        pixels.get(values);
        BufferedImage image = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 256; y++) image.setRGB(0, y, 256, 1, values, (255 - y) * 256, 256);
        return image;
    }

    private static void drawFluid(Minecraft mc, FluidStack fluid) {
        IIcon icon = fluid.getFluid()
            .getIcon(fluid);
        if (icon == null) throw new IllegalStateException("fluid_icon_unavailable");
        mc.getTextureManager()
            .bindTexture(new ResourceLocation("textures/atlas/blocks.png"));
        int color = fluid.getFluid()
            .getColor(fluid);
        GL11.glColor4f((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
        net.minecraft.client.renderer.Tessellator t = net.minecraft.client.renderer.Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(1, 17, 0, icon.getMinU(), icon.getMaxV());
        t.addVertexWithUV(17, 17, 0, icon.getMaxU(), icon.getMaxV());
        t.addVertexWithUV(17, 1, 0, icon.getMaxU(), icon.getMinV());
        t.addVertexWithUV(1, 1, 0, icon.getMinU(), icon.getMinV());
        t.draw();
    }
}
