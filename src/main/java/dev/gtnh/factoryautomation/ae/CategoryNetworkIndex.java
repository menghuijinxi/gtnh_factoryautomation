package dev.gtnh.factoryautomation.ae;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.storage.IBaseMonitor;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.IMEMonitorHandlerReceiver;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.cache.NetworkMonitor;
import appeng.util.IterationCounter;

/** One shared index and listener per ME network, including exact NBT/damage variants. Server thread only. */
public final class CategoryNetworkIndex implements IMEMonitorHandlerReceiver<IAEItemStack> {

    private static final Map<IMEMonitor<IAEItemStack>, CategoryNetworkIndex> NETWORKS = new WeakHashMap<>();
    private final WeakReference<IMEMonitor<IAEItemStack>> monitor;
    private final CategoryClassifier classifier = new CategoryClassifier();
    private final CategoryCandidates<IAEItemStack, IAEItemStack> candidates = new CategoryCandidates<>();
    private boolean dirty = true;

    private CategoryNetworkIndex(IMEMonitor<IAEItemStack> source) {
        monitor = new WeakReference<>(source);
        source.addListener(this, this);
    }

    public static CategoryNetworkIndex get(IMEMonitor<IAEItemStack> monitor) {
        CategoryNetworkIndex index = NETWORKS.computeIfAbsent(monitor, CategoryNetworkIndex::new);
        index.refresh();
        return index;
    }

    public static void clearNetworks() {
        for (CategoryNetworkIndex index : NETWORKS.values()) {
            IMEMonitor<IAEItemStack> source = index.monitor.get();
            if (source != null) source.removeListener(index);
        }
        NETWORKS.clear();
        CategoryPartitionList.clearCache();
        SifterOreMaterials.clear();
    }

    private void refresh() {
        if (!dirty) return;
        IMEMonitor<IAEItemStack> source = monitor.get();
        if (source == null) return;
        candidates.clear();
        for (IAEItemStack stack : source.getStorageList()) update(stack, stack);
        dirty = false;
    }

    private void update(IAEItemStack key, IAEItemStack available) {
        if (available == null || available.getStackSize() <= 0) {
            candidates.remove(key);
            return;
        }
        int categories = classifier.classify(available.getItemStack());
        if (categories != 0) {
            IAEItemStack copy = available.copy();
            candidates.put(copy, copy, categories);
        }
    }

    public int selectedSize(int mask) {
        return candidates.selectedSize(mask);
    }

    public IAEItemStack next(int mask, CategoryCandidates.Cursor cursor) {
        return candidates.next(mask, cursor);
    }

    @Override
    public boolean isValid(Object token) {
        return token == this && monitor.get() != null;
    }

    @Override
    public void postChange(IBaseMonitor<IAEItemStack> changedMonitor, Iterable<IAEItemStack> change,
        BaseActionSource actionSource) {
        if (dirty) return;
        IMEMonitor<IAEItemStack> source = monitor.get();
        if (source instanceof NetworkMonitor<?>) {
            NetworkMonitor<IAEItemStack> network = (NetworkMonitor<IAEItemStack>) source;
            for (IAEItemStack stack : change) {
                if (stack == null) continue;
                // AE's callbacks are not uniformly signed deltas. Resolve only the changed exact item;
                // getStorageList() here would rebuild every unrelated item after each extraction.
                update(
                    stack,
                    network.getHandler()
                        .getAvailableItem(stack, IterationCounter.fetchNewId()));
            }
        } else {
            // Compatibility fallback for monitors supplied by other mods. Rebuild lazily, once before use.
            dirty = true;
        }
    }

    @Override
    public void onListUpdate() {
        dirty = true;
    }
}
