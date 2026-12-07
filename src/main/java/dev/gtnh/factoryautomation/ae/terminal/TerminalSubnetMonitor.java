package dev.gtnh.factoryautomation.ae.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.storage.IBaseMonitor;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.IMEMonitorHandlerReceiver;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.me.cache.GridStorageCache;
import appeng.me.cache.NetworkMonitor;
import appeng.me.storage.MEPassThrough;
import appeng.me.storage.NetworkInventoryHandler;
import appeng.util.IterationCounter;

/** A container-owned view. Forward changes to the viewer, never back into the network's watchers. */
public final class TerminalSubnetMonitor<T extends IAEStack<T>> extends MEPassThrough<T>
    implements IMEMonitor<T>, IMEMonitorHandlerReceiver<T> {

    private final IMEMonitor<T> source;
    private final IAEStackType<T> type;
    private final Supplier<? extends Iterable<IMEInventoryHandler<T>>> handlers;
    private final Map<IMEMonitorHandlerReceiver<T>, Object> listeners = new IdentityHashMap<>();
    private IItemList<T> knownItems;

    @SuppressWarnings("unchecked")
    public TerminalSubnetMonitor(GridStorageCache storage, IAEStackType<T> type) {
        this((IMEMonitor<T>) storage.getMEMonitor(type), type, () -> {
            IMEInventoryHandler<T> inventory = ((NetworkMonitor<T>) storage.getMEMonitor(type)).getHandler();
            return inventory instanceof NetworkInventoryHandler<T> network ? network.getHandlers()
                : Collections.singletonList(inventory);
        });
    }

    TerminalSubnetMonitor(IMEMonitor<T> source, IAEStackType<T> type,
        Supplier<? extends Iterable<IMEInventoryHandler<T>>> handlers) {
        super(source, type);
        this.source = source;
        this.type = type;
        this.handlers = handlers;
    }

    public IMEMonitor<T> source() {
        return source;
    }

    @Override
    public IItemList<T> getStorageList() {
        IItemList<T> result = type.createPrimitiveList();
        int iteration = IterationCounter.fetchNewId();
        for (IMEInventoryHandler<T> handler : handlers.get()) {
            if (handler == null || handler.getExternalNetworkInventory() != null) continue;
            IItemList<T> current = handler.getAvailableItems(type.createPrimitiveList(), iteration);
            for (T item : current) result.add(item.copy());
        }
        knownItems = result;
        return result;
    }

    @Override
    public IItemList<T> getAvailableItems(IItemList<T> out, int iteration) {
        return getAvailableItems(out, iteration, Optional.empty());
    }

    @Override
    public IItemList<T> getAvailableItems(IItemList<T> out, int iteration, Optional<Predicate<T>> filter) {
        for (T item : getStorageList()) if (!filter.isPresent() || filter.get().test(item)) out.add(item.copy());
        return out;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void addListener(IMEMonitorHandlerReceiver listener, Object verificationToken) {
        boolean subscribe = listeners.isEmpty();
        listeners.put(listener, verificationToken);
        if (subscribe) source.addListener(this, source);
    }

    @Override
    public void removeListener(IMEMonitorHandlerReceiver listener) {
        if (listeners.containsKey(listener)) {
            listeners.remove(listener);
            if (listeners.isEmpty()) source.removeListener(this);
        }
    }

    @Override
    public boolean isValid(Object verificationToken) {
        return verificationToken == source && !listeners.isEmpty();
    }

    @Override
    public void postChange(IBaseMonitor<T> monitor, Iterable<T> change, BaseActionSource actionSource) {
        for (IMEMonitorHandlerReceiver<T> listener : new ArrayList<>(listeners.keySet())) {
            if (!listeners.containsKey(listener)) continue;
            if (listener.isValid(listeners.get(listener))) listener.postChange(this, change, actionSource);
            else removeListener(listener);
        }
    }

    @Override
    public void onListUpdate() {
        IItemList<T> previous = knownItems;
        IItemList<T> changed = type.createPrimitiveList();
        if (previous != null) for (T item : previous) changed.add(item.copy());
        for (T item : getStorageList()) changed.add(item.copy());
        // Include disappeared identities so the native container sends their new count of zero.
        postChange(source, changed, null);
    }
}
