package dev.gtnh.factoryautomation.client;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import appeng.container.implementations.ContainerCraftConfirm;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.recipe.IRecipeHandler;
import dev.gtnh.factoryautomation.ae.terminal.TerminalContainer;

/** A crafting plan has no recipe slots; transfer its workbench recipes through a native pattern page. */
public final class TerminalCraftingNei implements IOverlayHandler {

    public static boolean supports(GuiContainer gui, IRecipeHandler handler) {
        return gui.inventorySlots instanceof ContainerCraftConfirm
            && gui.inventorySlots instanceof TerminalContainer container
            && container.factoryautomation$terminal() != null
            && ("crafting".equals(handler.getOverlayIdentifier())
                || "crafting2x2".equals(handler.getOverlayIdentifier()));
    }

    private static NBTTagCompound recipe(IRecipeHandler handler, int index) {
        if (index < 0 || index >= handler.numRecipes()) return null;
        ItemStack[] grid = new ItemStack[9];
        boolean occupied = false;
        for (PositionedStack ingredient : handler.getIngredientStacks(index)) {
            int x = ingredient.relx - 25;
            int y = ingredient.rely - 6;
            if (x < 0 || x > 36 || y < 0 || y > 36 || x % 18 != 0 || y % 18 != 0 || ingredient.item == null)
                return null;
            int slot = x / 18 + y / 18 * 3;
            if (grid[slot] != null) return null;
            grid[slot] = ingredient.item.copy();
            grid[slot].stackSize = 1;
            occupied = true;
        }
        if (!occupied) return null;
        NBTTagList inputs = new NBTTagList();
        for (ItemStack item : grid)
            inputs.appendTag(item == null ? new NBTTagCompound() : item.writeToNBT(new NBTTagCompound()));
        NBTTagCompound request = new NBTTagCompound();
        request.setString("action", "importCrafting");
        request.setTag("inputs", inputs);
        return request;
    }

    @Override
    public boolean canFillCraftingGrid(GuiContainer gui, IRecipeHandler handler, int index) {
        return supports(gui, handler) && recipe(handler, index) != null;
    }

    @Override
    public boolean requireShiftForOverlayRecipe() {
        return false;
    }

    @Override
    public void overlayRecipe(GuiContainer gui, IRecipeHandler handler, int index, boolean shift) {
        if (!supports(gui, handler)) return;
        NBTTagCompound request = recipe(handler, index);
        if (request != null)
            ((TerminalContainer) gui.inventorySlots).factoryautomation$terminal().request.send(request);
    }
}
