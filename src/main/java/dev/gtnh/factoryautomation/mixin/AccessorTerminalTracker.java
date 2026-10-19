package dev.gtnh.factoryautomation.mixin;

import net.minecraft.inventory.IInventory;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import dev.gtnh.factoryautomation.ae.terminal.TerminalTrackedInventory;

@Mixin(targets = "appeng.container.implementations.ContainerInterfaceTerminal$InvTracker", remap = false)
public interface AccessorTerminalTracker extends TerminalTrackedInventory {

    @Override
    @Accessor("patterns")
    IInventory factoryautomation$patterns();
}
