package dev.gtnh.factoryautomation.mixin;

import net.minecraft.client.gui.Gui;
import net.minecraft.inventory.Container;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.client.gui.AEBaseGui;
import appeng.client.gui.implementations.GuiMEMonitorable;
import appeng.client.gui.widgets.GuiImgButton;
import appeng.client.gui.widgets.MEGuiTextField;
import appeng.container.implementations.ContainerPatternTerm;
import dev.gtnh.factoryautomation.client.TerminalPanel;
import dev.gtnh.factoryautomation.client.TerminalScreen;
import dev.gtnh.factoryautomation.client.TerminalViewState;

/** Add a native recipe header before the ghost slots, retaining AE's inventory and resize calculations. */
@Mixin(value = GuiMEMonitorable.class, remap = false)
public abstract class MixinFactoryTerminalLayout extends AEBaseGui {

    @Shadow
    protected int rows;
    @Shadow
    protected MEGuiTextField searchField;
    @Shadow
    private boolean viewCell;
    @Shadow
    private GuiImgButton craftingStatusImgBtn;
    @Shadow
    private GuiImgButton pinsStateButton;

    @Unique
    private TerminalViewState factoryautomation$view;
    @Unique
    private int factoryautomation$restoreScroll;
    @Unique
    private long factoryautomation$restoreUntil;
    @Unique
    private int factoryautomation$lastScroll;

    @Inject(method = { "initGui", "onGuiClosed" }, at = @At("HEAD"), remap = true)
    private void factoryautomation$saveView(CallbackInfo callback) {
        if (factoryautomation$view != null) factoryautomation$view.save(
            searchField,
            factoryautomation$restoreScroll >= 0 ? factoryautomation$restoreScroll : getScrollBar().getCurrentScroll());
    }

    @Inject(method = "initGui", at = @At("RETURN"), remap = true)
    private void factoryautomation$restoreView(CallbackInfo callback) {
        if (((TerminalScreen) this).factoryautomation$panel() == null) return;
        factoryautomation$view = TerminalViewState.restore(searchField);
        factoryautomation$restoreScroll = factoryautomation$view.scroll();
        factoryautomation$restoreUntil = mc.theWorld.getTotalWorldTime() + 20;
        factoryautomation$lastScroll = -1;
    }

    @Inject(method = "drawScreen", at = @At("RETURN"), remap = true)
    private void factoryautomation$restoreScroll(int mouseX, int mouseY, float partialTicks, CallbackInfo callback) {
        if (factoryautomation$view == null || factoryautomation$restoreScroll < 0) return;
        if (factoryautomation$lastScroll >= 0 && getScrollBar().getCurrentScroll() != factoryautomation$lastScroll) {
            factoryautomation$restoreScroll = -1;
            return;
        }
        // The native inventory arrives after initGui. Restore once its filtered scroll range exists.
        getScrollBar().setCurrentScroll(factoryautomation$restoreScroll);
        factoryautomation$lastScroll = getScrollBar().getCurrentScroll();
        if (getScrollBar().getCurrentScroll() == factoryautomation$restoreScroll
            || mc.theWorld.getTotalWorldTime() >= factoryautomation$restoreUntil) factoryautomation$restoreScroll = -1;
    }

    @Inject(method = "keyTyped", at = @At("HEAD"), remap = true)
    private void factoryautomation$stopScrollRestore(char typed, int key, CallbackInfo callback) {
        factoryautomation$restoreScroll = -1;
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), remap = true)
    private void factoryautomation$stopScrollRestore(int x, int y, int button, CallbackInfo callback) {
        factoryautomation$restoreScroll = -1;
    }

    @Shadow
    protected abstract void setReservedSpace(int space);

    @Shadow
    protected abstract String getBackground();

    @Shadow
    protected abstract void updateViewCells();

    protected MixinFactoryTerminalLayout(Container container) {
        super(container);
    }

    private boolean factoryautomation$recipe() {
        return inventorySlots instanceof ContainerPatternTerm
            && ((TerminalScreen) this).factoryautomation$panel() != null;
    }

    @Inject(method = "initGui", at = @At("HEAD"), remap = true)
    private void factoryautomation$space(CallbackInfo callback) {
        if (factoryautomation$recipe()) setReservedSpace(81 + TerminalPanel.RECIPE_HEIGHT);
    }

    @Inject(method = "initGui", at = @At("RETURN"), remap = true)
    private void factoryautomation$statusButton(CallbackInfo callback) {
        TerminalPanel panel = ((TerminalScreen) this).factoryautomation$panel();
        if (panel != null) {
            if (craftingStatusImgBtn != null) craftingStatusImgBtn.yPosition += 80;
            panel.layoutSubnetButton(buttonList);
        }
        if (factoryautomation$recipe() && pinsStateButton != null)
            pinsStateButton.yPosition += TerminalPanel.RECIPE_HEIGHT;
    }

    @Inject(method = "calculateRowsCount", at = @At("RETURN"), cancellable = true)
    private void factoryautomation$rows(CallbackInfoReturnable<Integer> callback) {
        if (factoryautomation$recipe()) callback.setReturnValue(
            Math.min(
                callback.getReturnValue(),
                Math.max(1, (height - 115 - 81 - TerminalPanel.RECIPE_HEIGHT - 4) / 18)));
    }

    @Inject(method = "drawBG", at = @At("HEAD"), cancellable = true)
    private void factoryautomation$background(int offsetX, int offsetY, int mouseX, int mouseY, CallbackInfo callback) {
        if (!factoryautomation$recipe()) return;
        bindTexture(getBackground());
        drawTexturedModalRect(offsetX, offsetY, 0, 0, 195, 18);
        if (viewCell) drawTexturedModalRect(offsetX + 195, offsetY, 195, 0, 47, 128);
        for (int row = 0; row < rows; row++) drawTexturedModalRect(offsetX, offsetY + 18 + row * 18, 0, 18, 195, 18);
        int lower = offsetY + 16 + rows * 18;
        drawTexturedModalRect(offsetX, lower, 0, 70, 195, 14);
        Gui.drawRect(offsetX, lower + 14, offsetX + 195, lower + 14 + TerminalPanel.RECIPE_HEIGHT, 0xFFC6C6C6);
        for (int row = 0; row < TerminalPanel.RECIPE_HEIGHT; row++) {
            drawTexturedModalRect(offsetX, lower + 14 + row, 0, 74, 7, 1);
            drawTexturedModalRect(offsetX + 188, lower + 14 + row, 188, 74, 7, 1);
        }
        drawTexturedModalRect(offsetX, lower + 14 + TerminalPanel.RECIPE_HEIGHT, 0, 84, 195, 166);
        searchField.drawTextBox();
        updateViewCells();
        callback.cancel();
    }
}
