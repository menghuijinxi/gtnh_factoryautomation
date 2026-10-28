package dev.gtnh.factoryautomation.mixin;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.gtnh.factoryautomation.monitor.ProductionContext;
import gregtech.api.util.GTRecipe;

@Mixin(value = GTRecipe.class, remap = false)
public abstract class MixinMonitorRecipe {

    @WrapMethod(method = "consumeInput")
    private void factoryautomation$consume(int multiplier, FluidStack[] fluids, ItemStack[] items,
        Operation<Void> original) {
        try (ProductionContext.Capture ignored = ProductionContext.capture(items, fluids)) {
            original.call(multiplier, fluids, items);
        }
    }
}
