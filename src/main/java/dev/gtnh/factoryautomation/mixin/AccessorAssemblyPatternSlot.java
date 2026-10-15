package dev.gtnh.factoryautomation.mixin;

import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;

@Mixin(value = MTEHatchCraftingInputME.PatternSlot.class, remap = false)
public interface AccessorAssemblyPatternSlot {

    @Accessor("itemInventory")
    List<ItemStack> factoryautomation$items();

    @Accessor("fluidInventory")
    List<FluidStack> factoryautomation$fluids();
}
