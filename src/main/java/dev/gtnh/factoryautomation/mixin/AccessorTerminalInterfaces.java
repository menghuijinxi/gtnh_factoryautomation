package dev.gtnh.factoryautomation.mixin;

import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import appeng.container.implementations.ContainerInterfaceTerminal;
import dev.gtnh.factoryautomation.ae.terminal.TerminalInterfaceTracking;

@Mixin(value = ContainerInterfaceTerminal.class, remap = false)
public interface AccessorTerminalInterfaces extends TerminalInterfaceTracking {

    @Override
    @Accessor("trackedById")
    Map<Long, ?> factoryautomation$tracked();
}
