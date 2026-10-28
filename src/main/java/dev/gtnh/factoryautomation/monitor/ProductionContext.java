package dev.gtnh.factoryautomation.monitor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchMultiInput;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;
import gregtech.common.tileentities.machines.MTEHatchInputME;

/**
 * Lexical scopes always close in finally, including failed native operations. No ownership is inferred from a viewer.
 */
public final class ProductionContext implements AutoCloseable {

    private static final ThreadLocal<ArrayDeque<ProductionContext>> STACK = ThreadLocal.withInitial(ArrayDeque::new);
    public final IGregTechTileEntity tile;
    public final boolean output;
    private final Set<Object> physical = Collections.newSetFromMap(new IdentityHashMap<>());
    private int suppression, consuming;

    private ProductionContext(IGregTechTileEntity tile, boolean output) {
        this.tile = tile;
        this.output = output;
    }

    public static ProductionContext begin(IGregTechTileEntity tile, boolean output) {
        try {
            return prepare(tile, output);
        } catch (RuntimeException | LinkageError failure) {
            MonitorRuntime.failure("begin", failure);
            return null;
        }
    }

    private static ProductionContext prepare(IGregTechTileEntity tile, boolean output) {
        if (tile == null || !tile.isServerSide() || MonitorRuntime.data() == null) return null;
        ProductionContext existing = current();
        if (existing != null && existing.tile == tile && existing.output == output) return null;
        ProductionContext context = new ProductionContext(tile, output);
        if (!output) {
            Object machine = tile.getMetaTileEntity();
            if (machine instanceof MTEBasicMachine basic) {
                Collections.addAll(context.physical, basic.mInventory);
                context.physical.add(basic.getFillableStack());
            } else if (machine instanceof MTEMultiBlockBase multi) {
                // Only demonstrably real stacks participate. ME mirrors and simulation copies are excluded by identity.
                for (MTEHatchInputBus bus : multi.mInputBusses)
                    if (bus != null && !(bus instanceof MTEHatchInputBusME) && bus.mInventory != null)
                        Collections.addAll(context.physical, bus.mInventory);
                for (MTEHatchInput hatch : multi.mInputHatches) {
                    if (hatch == null || hatch instanceof MTEHatchInputME) continue;
                    if (hatch instanceof MTEHatchMultiInput multiple)
                        Collections.addAll(context.physical, multiple.getStoredFluid());
                    else context.physical.add(hatch.getFillableStack());
                }
                Collections.addAll(context.physical, multi.mInventory);
            }
            context.physical.remove(null);
        }
        STACK.get()
            .push(context);
        return context;
    }

    public static ProductionContext current() {
        return STACK.get()
            .peek();
    }

    public static void suppress(boolean begin) {
        ProductionContext context = current();
        if (context != null) context.suppression += begin ? 1 : -1;
    }

    public static Capture capture(ItemStack[] items, FluidStack[] fluids) {
        ProductionContext context = current();
        if (context == null || context.output || context.suppression > 0) return null;
        if (context.consuming++ != 0) return new Capture(context, false);
        Capture capture = new Capture(context, true);
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        if (items != null)
            for (ItemStack item : items) if (item != null && context.physical.contains(item) && seen.add(item))
                capture.items.add(new ItemAmount(item));
        if (fluids != null)
            for (FluidStack fluid : fluids) if (fluid != null && context.physical.contains(fluid) && seen.add(fluid))
                capture.fluids.add(new FluidAmount(fluid));
        return capture;
    }

    private static final class ItemAmount {

        final ItemStack stack;
        final int count;

        ItemAmount(ItemStack stack) {
            this.stack = stack;
            count = Math.max(0, stack.stackSize);
        }
    }

    private static final class FluidAmount {

        final FluidStack stack;
        final int count;

        FluidAmount(FluidStack stack) {
            this.stack = stack;
            count = Math.max(0, stack.amount);
        }
    }

    public static final class Capture implements AutoCloseable {

        private final ProductionContext context;
        private final boolean root;
        private final List<ItemAmount> items = new ArrayList<>();
        private final List<FluidAmount> fluids = new ArrayList<>();

        private Capture(ProductionContext context, boolean root) {
            this.context = context;
            this.root = root;
        }

        @Override
        public void close() {
            context.consuming--;
            if (!root) return;
            try {
                for (ItemAmount item : items) {
                    long delta = (long) item.count - Math.max(0, item.stack.stackSize);
                    if (delta > 0) MonitorRuntime.record(context.tile, MonitorResource.item(item.stack), false, delta);
                }
                for (FluidAmount fluid : fluids) {
                    long delta = (long) fluid.count - Math.max(0, fluid.stack.amount);
                    if (delta > 0)
                        MonitorRuntime.record(context.tile, MonitorResource.fluid(fluid.stack), false, delta);
                }
            } catch (RuntimeException | LinkageError failure) {
                MonitorRuntime.failure("consume", failure);
            }
        }
    }

    public static void item(ItemStack item, long amount, boolean output) {
        try {
            ProductionContext context = current();
            if (context != null && context.suppression == 0 && context.output == output && item != null && amount > 0)
                MonitorRuntime.record(context.tile, MonitorResource.item(item), output, amount);
        } catch (RuntimeException | LinkageError failure) {
            MonitorRuntime.failure("item", failure);
        }
    }

    public static void fluid(FluidStack fluid, long amount, boolean output) {
        try {
            ProductionContext context = current();
            if (context != null && context.suppression == 0 && context.output == output && fluid != null && amount > 0)
                MonitorRuntime.record(context.tile, MonitorResource.fluid(fluid), output, amount);
        } catch (RuntimeException | LinkageError failure) {
            MonitorRuntime.failure("fluid", failure);
        }
    }

    @Override
    public void close() {
        if (STACK.get()
            .peek() != this) {
            MonitorRuntime.failure("context", new IllegalStateException("Unbalanced production context"));
            STACK.remove();
        } else {
            STACK.get()
                .pop();
            if (STACK.get()
                .isEmpty()) STACK.remove();
        }
    }

    public static void clear() {
        STACK.remove();
    }

    public static void committed(ProductionContext context, Map<MonitorResource, Long> amounts) {
        if (context == null || !context.output) return;
        for (Map.Entry<MonitorResource, Long> entry : amounts.entrySet())
            MonitorRuntime.record(context.tile, entry.getKey(), true, entry.getValue());
    }
}
