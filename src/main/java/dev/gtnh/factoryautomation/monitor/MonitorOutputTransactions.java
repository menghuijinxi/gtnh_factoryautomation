package dev.gtnh.factoryautomation.monitor;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.enums.OutputBusType;
import gregtech.api.enums.OutputHatchType;
import gregtech.api.interfaces.IOutputBus;
import gregtech.api.interfaces.IOutputBusTransaction;
import gregtech.api.interfaces.IOutputHatch;
import gregtech.api.interfaces.IOutputHatchTransaction;
import gregtech.api.interfaces.IOutputTransaction;
import gregtech.api.util.GTUtility;

/** Only wraps helpers constructed in the actual completion scope; capacity probes keep their original transactions. */
public final class MonitorOutputTransactions {

    public static IOutputBusTransaction item(IOutputBusTransaction delegate) {
        try {
            ProductionContext context = ProductionContext.current();
            return context == null || !context.output
                || delegate.getBus()
                    .getBusType() == OutputBusType.Void ? delegate : new Items(delegate, context);
        } catch (RuntimeException | LinkageError failure) {
            MonitorRuntime.failure("itemTransaction", failure);
            return delegate;
        }
    }

    public static IOutputHatchTransaction fluid(IOutputHatchTransaction delegate) {
        try {
            ProductionContext context = ProductionContext.current();
            return context == null || !context.output
                || delegate.getHatch()
                    .getHatchType() == OutputHatchType.Void ? delegate : new Fluids(delegate, context);
        } catch (RuntimeException | LinkageError failure) {
            MonitorRuntime.failure("fluidTransaction", failure);
            return delegate;
        }
    }

    private abstract static class Transaction<ID, T> implements IOutputTransaction<ID, T>,
        IOutputTransaction.IRecipeCheckAware, IOutputTransaction.IProtectOutputAware {

        final IOutputTransaction<ID, T> delegate;
        final ProductionContext context;
        final Map<MonitorResource, Long> amounts = new LinkedHashMap<>();
        boolean committed;

        Transaction(IOutputTransaction<ID, T> delegate, ProductionContext context) {
            this.delegate = delegate;
            this.context = context;
        }

        @Override
        public boolean isFiltered() {
            return delegate.isFiltered();
        }

        @Override
        public boolean isFilteredTo(ID id) {
            return delegate.isFilteredTo(id);
        }

        @Override
        public boolean hasAvailableSpace() {
            return delegate.hasAvailableSpace();
        }

        @Override
        public void complete(ID id) {
            delegate.complete(id);
        }

        @Override
        public boolean needsTotalParallelData() {
            return delegate.needsTotalParallelData();
        }

        @Override
        public void setRecipeCheck(boolean value) {
            if (delegate instanceof IRecipeCheckAware aware) aware.setRecipeCheck(value);
        }

        @Override
        public void setProtectOutput(boolean value) {
            if (delegate instanceof IProtectOutputAware aware) aware.setProtectOutput(value);
        }

        @Override
        public void commit() {
            delegate.commit();
            if (!committed) {
                committed = true;
                ProductionContext.committed(context, amounts);
            }
        }

        void accepted(MonitorResource resource, long amount) {
            if (amount > 0 && resource != null) amounts.merge(resource, amount, Math::addExact);
        }
    }

    private static final class Items extends Transaction<GTUtility.ItemId, ItemStack> implements IOutputBusTransaction {

        private final IOutputBusTransaction original;

        Items(IOutputBusTransaction delegate, ProductionContext context) {
            super(delegate, context);
            original = delegate;
        }

        @Override
        public IOutputBus getBus() {
            return original.getBus();
        }

        @Override
        public boolean storePartial(GTUtility.ItemId id, ItemStack stack, long total, long parallel) {
            int before = stack.stackSize;
            boolean result = original.storePartial(id, stack, total, parallel);
            try {
                accepted(MonitorResource.item(stack), (long) before - stack.stackSize);
            } catch (RuntimeException | LinkageError e) {
                MonitorRuntime.failure("outputItems", e);
            }
            return result;
        }
    }

    private static final class Fluids extends Transaction<GTUtility.FluidId, FluidStack>
        implements IOutputHatchTransaction {

        private final IOutputHatchTransaction original;

        Fluids(IOutputHatchTransaction delegate, ProductionContext context) {
            super(delegate, context);
            original = delegate;
        }

        @Override
        public IOutputHatch getHatch() {
            return original.getHatch();
        }

        @Override
        public boolean storePartial(GTUtility.FluidId id, FluidStack stack, long total, long parallel) {
            int before = stack.amount;
            boolean result = original.storePartial(id, stack, total, parallel);
            try {
                accepted(MonitorResource.fluid(stack), (long) before - stack.amount);
            } catch (RuntimeException | LinkageError e) {
                MonitorRuntime.failure("outputFluids", e);
            }
            return result;
        }
    }

    private MonitorOutputTransactions() {}
}
