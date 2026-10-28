package dev.gtnh.factoryautomation.mixin;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.gtnh.factoryautomation.monitor.ProductionContext;
import gregtech.api.recipe.check.SingleRecipeCheck;

@Mixin(value = SingleRecipeCheck.class, remap = false)
public abstract class MixinMonitorLockedRecipe {

    @WrapMethod(method = "checkRecipeInputs")
    private int factoryautomation$consume(boolean consume, int parallels, ItemStack[] items, FluidStack[] fluids,
        Operation<Integer> original) {
        try (ProductionContext.Capture ignored = consume ? ProductionContext.capture(items, fluids) : null) {
            return original.call(consume, parallels, items, fluids);
        }
    }
}
