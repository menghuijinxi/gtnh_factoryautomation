package dev.gtnh.factoryautomation.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.gtnh.factoryautomation.ae.terminal.TerminalContainer;

@Mixin(targets = "appeng.client.gui.implementations.GuiInterfaceTerminal$InterfaceTerminalEntry", remap = false)
public abstract class MixinFactoryTerminalInterfaceEntry {

    @Shadow
    private long id;
    @Shadow
    private int rowSize;
    @Shadow
    private int dispY;
    @Shadow
    private appeng.tile.inventory.AppEngInternalInventory inv;

    @Inject(
        method = "mouseClicked",
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Keyboard;isKeyDown(I)Z", ordinal = 2),
        cancellable = true)
    private void factoryautomation$detail(int mouseX, int mouseY, int button,
        CallbackInfoReturnable<Boolean> callback) {
        Minecraft mc = Minecraft.getMinecraft();
        if (button != 0 || GuiScreen.isShiftKeyDown()
            || GuiScreen.isCtrlKeyDown()
            || Keyboard.isKeyDown(Keyboard.KEY_SPACE)
            || mc.thePlayer.inventory.getItemStack() != null
            || !(mc.thePlayer.openContainer instanceof TerminalContainer terminal)
            || terminal.factoryautomation$terminal() == null) return;
        int slot = ((mouseY - dispY - 1) / 18) * rowSize + (mouseX - (174 - rowSize * 18) - 1) / 18;
        net.minecraft.item.ItemStack pattern = inv.getStackInSlot(slot);
        if (pattern == null || !(pattern.getItem() instanceof appeng.api.implementations.ICraftingPatternItem)) return;
        net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
        tag.setString("action", "detail");
        tag.setLong("interface", id);
        tag.setInteger("slot", slot);
        terminal.factoryautomation$terminal().request.send(tag);
        callback.setReturnValue(true);
    }
}
