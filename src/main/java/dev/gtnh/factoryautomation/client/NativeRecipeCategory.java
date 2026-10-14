package dev.gtnh.factoryautomation.client;

import java.awt.image.BufferedImage;

import net.minecraft.item.ItemStack;

import org.lwjgl.opengl.GL11;

import codechicken.nei.PositionedStack;
import codechicken.nei.drawable.DrawableResource;
import codechicken.nei.recipe.GuiRecipeTab;
import codechicken.nei.recipe.HandlerInfo;
import codechicken.nei.recipe.RecipeCatalysts;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Use the mod's NEI tab registration, including explicit tab images and catalyst priority. */
@SideOnly(Side.CLIENT)
final class NativeRecipeCategory {

    final ItemStack item;
    final DrawableResource image;

    NativeRecipeCategory(String id) {
        HandlerInfo info = GuiRecipeTab.handlerMap.get(id);
        image = info == null ? null : info.getImage();
        ItemStack candidate = info == null ? null : info.getItemStack();
        if (candidate == null && image == null) {
            for (PositionedStack catalyst : RecipeCatalysts.getRecipeCatalysts(id)) {
                if (catalyst.item != null) {
                    candidate = catalyst.item;
                    break;
                }
            }
        }
        item = candidate == null ? null : candidate.copy();
        if (item != null) item.stackSize = 1;
    }

    BufferedImage render() {
        if (image == null) {
            if (item == null) throw new IllegalStateException("recipe_category_icon_unavailable");
            return NativePresentationRenderer.render(item, null);
        }
        return NativePresentationRenderer.render(null, null, () -> {
            float scale = 16F / Math.max(1, Math.max(image.getWidth(), image.getHeight()));
            GL11.glTranslatef((18 - image.getWidth() * scale) / 2, (18 - image.getHeight() * scale) / 2, 0);
            GL11.glScalef(scale, scale, 1);
            image.draw(0, 0);
        });
    }
}
