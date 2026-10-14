package dev.gtnh.aechinesenumbers.mixin;

import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widgets.AbstractFluidDisplayWidget;

import dev.gtnh.aechinesenumbers.ChineseNumberFormat;
import dev.gtnh.aechinesenumbers.client.CommonSlotNumberRenderer;

@Mixin(value = AbstractFluidDisplayWidget.class, remap = false)
public abstract class MixinModularFluidOverlay {

    @Shadow
    protected abstract FluidStack getFluidStack();

    @Redirect(
        method = "drawOverlay",
        at = @At(
            value = "INVOKE",
            target = "Lcom/cleanroommc/modularui/drawable/GuiDraw;drawScaledAlignedTextInBox(Ljava/lang/String;IIIILcom/cleanroommc/modularui/utils/Alignment;)V"))
    private void aechinesenumbers$amount(String text, int x, int y, int width, int height, Alignment alignment) {
        AbstractFluidDisplayWidget<?> slot = (AbstractFluidDisplayWidget<?>) (Object) this;
        FluidStack fluid = getFluidStack();
        double amount = fluid == null ? 0 : slot.getBaseUnitAmount(fluid.amount);
        if (amount >= 1000 && alignment == Alignment.BottomRight) {
            CommonSlotNumberRenderer
                .draw(ChineseNumberFormat.format((long) amount) + slot.getBaseUnit(), x, y, width, height);
        } else {
            GuiDraw.drawScaledAlignedTextInBox(text, x, y, width, height, alignment);
        }
    }
}
