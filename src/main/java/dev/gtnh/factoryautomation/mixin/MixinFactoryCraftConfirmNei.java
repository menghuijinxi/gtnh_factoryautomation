package dev.gtnh.factoryautomation.mixin;

import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.api.storage.data.IAEStack;
import appeng.client.gui.implementations.GuiCraftConfirm;
import appeng.client.gui.widgets.GuiScrollbar;
import appeng.client.gui.widgets.MEGuiTextField;
import appeng.container.AEBaseContainer;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiUsageRecipe;
import dev.gtnh.factoryautomation.ae.terminal.TerminalAccess;

/** The crafting plan renders virtual entries rather than clickable inventory slots. */
@Mixin(value = GuiCraftConfirm.class, remap = false)
public abstract class MixinFactoryCraftConfirmNei extends GuiContainer {

    @Shadow
    private GuiCraftConfirm.DisplayMode displayMode;
    @Shadow
    private int rows;
    @Shadow
    @Final
    private List<IAEStack<?>> filteredVisual;
    @Shadow
    @Final
    private GuiScrollbar scrollbar;
    @Shadow
    private MEGuiTextField searchField;

    @Shadow
    private void setScrollBar() {}

    @Unique
    private String factoryautomation$search;
    @Unique
    private int factoryautomation$scroll;

    protected MixinFactoryCraftConfirmNei(Container container) {
        super(container);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, remap = true)
    private void factoryautomation$recipe(int mouseX, int mouseY, int button, CallbackInfo callback) {
        if (button != 0 && button != 1 || displayMode != GuiCraftConfirm.DisplayMode.LIST
            || !(inventorySlots instanceof AEBaseContainer container)
            || !TerminalAccess.supports(container.getTarget())) return;
        // Match the rendered 3-column grid, including the one-pixel column and two-pixel row gaps.
        int x = mouseX - guiLeft - 9;
        int y = mouseY - guiTop - 22;
        if (x < 0 || x >= 3 * 68 || y < 0 || y >= rows * 23 || x % 68 >= 67 || y % 23 >= 21) return;
        int index = scrollbar.getCurrentScroll() * 3 + y / 23 * 3 + x / 68;
        if (index >= filteredVisual.size()) return;
        IAEStack<?> entry = filteredVisual.get(index);
        ItemStack stack = entry == null ? null : entry.getItemStackForNEI();
        if (stack == null) return;
        factoryautomation$search = searchField.getText();
        factoryautomation$scroll = scrollbar.getCurrentScroll();
        searchField.setFocused(false);
        boolean opened = button == 0 ? GuiCraftingRecipe.openRecipeGui("item", stack.copy())
            : GuiUsageRecipe.openRecipeGui("item", stack.copy());
        if (opened) callback.cancel();
        else factoryautomation$search = null;
    }

    @Inject(method = "initGui", at = @At("RETURN"), remap = true)
    private void factoryautomation$return(CallbackInfo callback) {
        if (factoryautomation$search == null) return;
        // NEI returns to the same screen, but Minecraft calls initGui and recreates its search field.
        searchField.setText(factoryautomation$search);
        setScrollBar();
        scrollbar.setCurrentScroll(factoryautomation$scroll);
        factoryautomation$search = null;
    }
}
