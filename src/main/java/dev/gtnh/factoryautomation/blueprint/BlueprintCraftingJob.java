package dev.gtnh.factoryautomation.blueprint;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;

import net.minecraft.world.World;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.crafting.v2.CraftingJobV2;

/** Add the synthetic root only to this calculator's snapshot; no pattern is advertised to other AE users. */
public final class BlueprintCraftingJob {

    private BlueprintCraftingJob() {}

    public static CraftingJobV2<IAEItemStack> create(World world, IGrid grid, BaseActionSource source,
        BlueprintBatchPattern pattern) {
        // AE's crafting-tree serializer registers exact classes, so return the native job class.
        CraftingJobV2<IAEItemStack> job = new CraftingJobV2<>(
            world,
            calculationGrid(grid, pattern),
            source,
            pattern.getOutputs()[0].copy(),
            null);
        // The statistics already subtract available items. Reserve those existing final materials for the build;
        // the synthetic root must craft exactly the requested shortage instead of reusing that same stock again.
        for (IAEItemStack input : pattern.getInputs()) {
            job.getContext().itemModel.ignore(input);
            // The confirmation page subtracts this snapshot from simulated requirements to display missing items.
            // Those final materials were already allocated to the blueprint and are not available for this job.
            job.getContext().availableCache.ignore(input);
        }
        return job;
    }

    private static IGrid calculationGrid(IGrid grid, BlueprintBatchPattern pattern) {
        ICraftingGrid nativeCrafting = grid.getCache(ICraftingGrid.class);
        ImmutableMap.Builder<IAEStack<?>, ImmutableList<ICraftingPatternDetails>> builder = ImmutableMap.builder();
        builder.putAll(nativeCrafting.getCraftingMultiPatterns());
        builder.put(pattern.getOutputs()[0], ImmutableList.of(pattern));
        ImmutableMap<IAEStack<?>, ImmutableList<ICraftingPatternDetails>> patterns = builder.build();
        ICraftingGrid crafting = (ICraftingGrid) Proxy.newProxyInstance(
            ICraftingGrid.class.getClassLoader(),
            new Class<?>[] { ICraftingGrid.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("getCraftingMultiPatterns")) return patterns;
                return invoke(method, nativeCrafting, args);
            });
        return (IGrid) Proxy
            .newProxyInstance(IGrid.class.getClassLoader(), new Class<?>[] { IGrid.class }, (proxy, method, args) -> {
                if (method.getName()
                    .equals("getCache") && args[0] == ICraftingGrid.class) return crafting;
                return invoke(method, grid, args);
            });
    }

    private static Object invoke(java.lang.reflect.Method method, Object target, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }
}
