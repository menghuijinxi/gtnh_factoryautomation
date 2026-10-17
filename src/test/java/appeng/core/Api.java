package appeng.core;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;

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
    /** Scoped native item definitions for encoder tests; empty during ordinary storage tests. */
    public static final Map<String, ItemStack> ITEM_DEFINITIONS = new HashMap<>();
    public static final IAppEngApi INSTANCE = view(IAppEngApi.class);

    private Api() {}

    private static <T> T view(Class<T> type) {
        return view(type, null);
    }

    private static <T> T view(Class<T> type, String definition) {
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
                        ItemStack template = ITEM_DEFINITIONS.get(definition);
                        if (template == null) return Optional.absent();
                        ItemStack stack = template.copy();
                        stack.stackSize = (Integer) args[0];
                        return Optional.of(stack);
                    case "isSameAs":
                        ItemStack expected = ITEM_DEFINITIONS.get(definition);
                        return expected != null && args[0] instanceof ItemStack actual
                            && expected.isItemEqual(actual)
                            && ItemStack.areItemStackTagsEqual(expected, actual);
                    case "blankPattern":
                    case "encodedPattern":
                    case "encodedUltimatePattern":
                        return view(method.getReturnType(), method.getName());
                    case "definitions":
                    case "items":
                    case "materials":
                    case "blocks":
                    case "iface":
                    case "registries":
                        return view(method.getReturnType());
                    default:
                        throw new AssertionError("Unexpected headless AE API call: " + method);
                }
            }));
    }
}
