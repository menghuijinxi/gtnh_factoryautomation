package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;

@Mixin(value = MTEHatchCraftingInputME.class, remap = false)
public interface AccessorAssemblyPatternBuffer {

    @Accessor("internalInventory")
    MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME>[] factoryautomation$patternSlots();

    @Accessor("patternDetailsPatternSlotMap")
    java.util.Map<appeng.api.networking.crafting.ICraftingPatternDetails, MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME>> factoryautomation$patternMap();
}
