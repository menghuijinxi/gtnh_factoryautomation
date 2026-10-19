package dev.gtnh.factoryautomation.client;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.nbt.NBTTagCompound;

import appeng.container.implementations.ContainerCraftConfirm;
import appeng.container.implementations.ContainerPatternTerm;
import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.recipe.IRecipeHandler;
import dev.gtnh.factoryautomation.ae.terminal.RecipeReference;
import dev.gtnh.factoryautomation.ae.terminal.TerminalContainer;
import gregtech.nei.GTNEIDefaultHandler;

public final class TerminalNei implements IOverlayHandler {

    public static boolean supports(GuiContainer gui, Object handler) {
        return handler instanceof GTNEIDefaultHandler
            && (gui.inventorySlots instanceof ContainerPatternTerm
                || gui.inventorySlots instanceof ContainerCraftConfirm)
            && gui.inventorySlots instanceof TerminalContainer container
            && container.factoryautomation$terminal() != null;
    }

    @Override
    public boolean requireShiftForOverlayRecipe() {
        return false;
    }

    @Override
    public void overlayRecipe(GuiContainer gui, IRecipeHandler handler, int index, boolean shift) {
        if (!supports(gui, handler)) return;
        GTNEIDefaultHandler gt = (GTNEIDefaultHandler) handler;
        if (index < 0 || index >= gt.arecipes.size()
            || !(gt.arecipes.get(index) instanceof GTNEIDefaultHandler.CachedDefaultRecipe cached)) return;
        NBTTagCompound ref = RecipeReference.of(gt.getRecipeMap(), cached.mRecipe);
        ref.setString("action", "import");
        ((TerminalContainer) gui.inventorySlots).factoryautomation$terminal().request.send(ref);
    }
}
