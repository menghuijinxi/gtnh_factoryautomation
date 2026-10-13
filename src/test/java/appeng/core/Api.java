package appeng.core;

import java.lang.reflect.Proxy;

import com.google.common.base.Optional;

import appeng.api.IAppEngApi;
import appeng.core.api.ApiStorage;
import appeng.core.features.registries.CellRegistry;
import appeng.core.features.registries.SpecialComparisonRegistry;

/**
 * Headless API bootstrap only. The real bootstrap registers every AE block and optional mod interface.
 * Storage, item stacks, crafting calculators and CPUs remain the actual pinned AE implementation.
 * This class is exclusively in the test source set and is never packaged in the mod.
 */
public final class Api {

    private static final ApiStorage STORAGE = new ApiStorage();
    private static final SpecialComparisonRegistry COMPARISONS = new SpecialComparisonRegistry();
    private static final CellRegistry CELLS = new CellRegistry();
    public static final IAppEngApi INSTANCE = view(IAppEngApi.class);

    private Api() {}

    private static <T> T view(Class<T> type) {
        return type
            .cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "storage":
                        return STORAGE;
                    case "specialComparison":
                        return COMPARISONS;
                    case "cell":
                        return CELLS;
                    case "maybeStack":
                        return Optional.absent();
                    case "definitions":
                    case "items":
                    case "blocks":
                    case "iface":
                    case "encodedPattern":
                    case "registries":
                        return view(method.getReturnType());
                    default:
                        throw new AssertionError("Unexpected headless AE API call: " + method);
                }
            }));
    }
}
