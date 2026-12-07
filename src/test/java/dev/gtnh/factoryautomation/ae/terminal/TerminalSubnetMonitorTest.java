package dev.gtnh.factoryautomation.ae.terminal;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.config.Actionable;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.storage.IBaseMonitor;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.IMEMonitorHandlerReceiver;
import appeng.api.storage.IMENetworkInventory;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class TerminalSubnetMonitorTest {

    @BeforeClass
    public static void initializeVanilla() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @AfterClass
    public static void restoreVanilla() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    @Test
    public void localItemsIncludeCellsAndOrdinaryStorageButExcludeNetworkBridges() {
        assertLocalStorage(AEItemStack.create(ToolBagTestItems.ordinary(8)));
    }

    @Test
    public void localFluidsIncludeCellsAndOrdinaryStorageButExcludeNetworkBridges() {
        assertLocalStorage(fluid(8000));
    }

    @Test
    public void availableItemsUseTheSameScopeAndApplyTheRequestedFilter() {
        IAEItemStack first = AEItemStack.create(ToolBagTestItems.ordinary(8));
        IAEItemStack second = AEItemStack.create(ToolBagTestItems.ordinary(5));
        Fixture<IAEItemStack> fixture = new Fixture<>(first.getStackType());
        fixture.handlers.add(fixture.handler(false, first, second));
        fixture.handlers.add(fixture.handler(true, first.copy().setStackSize(100)));

        IItemList<IAEItemStack> out = fixture.type.createPrimitiveList();
        assertSame(out, fixture.view.getAvailableItems(out, 1));
        assertEquals(8, out.findPrecise(first).getStackSize());
        assertEquals(5, out.findPrecise(second).getStackSize());
        IItemList<IAEItemStack> filtered = fixture.type.createPrimitiveList();
        assertSame(
            filtered,
            fixture.view.getAvailableItems(filtered, 2, Optional.of(item -> item.getStackSize() > 5)));
        assertEquals(8, filtered.findPrecise(first).getStackSize());
        assertNull(filtered.findPrecise(second));
    }

    @Test
    public void sourceChangesReachEachViewerOnceWithItsOwnVerificationToken() {
        IAEItemStack item = AEItemStack.create(ToolBagTestItems.ordinary(8));
        Fixture<IAEItemStack> fixture = new Fixture<>(item.getStackType());
        Object firstToken = new Object();
        Object secondToken = new Object();
        Receiver<IAEItemStack> first = new Receiver<>(firstToken);
        Receiver<IAEItemStack> second = new Receiver<>(secondToken);
        fixture.view.addListener(first, firstToken);
        fixture.view.addListener(second, secondToken);

        assertEquals(1, fixture.subscriptions);
        assertSame(fixture.view, fixture.subscriber);
        assertSame(fixture.source, fixture.sourceToken);
        assertTrue(fixture.subscriber.isValid(fixture.sourceToken));
        assertFalse(fixture.subscriber.isValid(new Object()));
        fixture.fire(Collections.singletonList(item));
        assertEquals(1, first.changes.size());
        assertEquals(1, second.changes.size());
        assertSame(fixture.view, first.lastMonitor);
        assertSame(firstToken, first.lastVerificationToken);
        assertSame(secondToken, second.lastVerificationToken);
        assertEquals(8, first.changes.get(0).get(0).getStackSize());

        fixture.view.removeListener(first);
        assertEquals(0, fixture.unsubscriptions);
        second.valid = false;
        fixture.fire(Collections.singletonList(item));
        assertEquals(1, first.changes.size());
        assertEquals(1, second.changes.size());
        assertEquals(1, fixture.unsubscriptions);
        assertFalse(fixture.view.isValid(fixture.source));
        fixture.view.removeListener(second);
        assertEquals(1, fixture.unsubscriptions);
    }

    @Test
    public void itemTopologyRefreshStillNotifiesIdentitiesThatDisappeared() {
        assertDisappearedIdentityIsNotified(AEItemStack.create(ToolBagTestItems.ordinary(8)));
    }

    @Test
    public void fluidTopologyRefreshStillNotifiesIdentitiesThatDisappeared() {
        assertDisappearedIdentityIsNotified(fluid(8000));
    }

    @Test
    public void openingAndClosingAnotherViewDoesNotLeaveTheOldViewSubscribed() {
        IAEItemStack item = AEItemStack.create(ToolBagTestItems.ordinary(8));
        Fixture<IAEItemStack> fixture = new Fixture<>(item.getStackType());
        Receiver<IAEItemStack> first = new Receiver<>(null);
        fixture.view.addListener(first, null);
        fixture.view.removeListener(first);
        assertEquals(1, fixture.unsubscriptions);
        Receiver<IAEItemStack> reopened = new Receiver<>(null);
        fixture.view.addListener(reopened, null);
        assertEquals(2, fixture.subscriptions);
        fixture.fire(Collections.singletonList(item));
        assertTrue(first.changes.isEmpty());
        assertEquals(1, reopened.changes.size());
        fixture.view.removeListener(reopened);
        assertEquals(2, fixture.unsubscriptions);
    }

    @Test
    public void inventoryActionsContinueToUseTheNativeNetworkMonitor() {
        IAEItemStack item = AEItemStack.create(ToolBagTestItems.ordinary(8));
        Fixture<IAEItemStack> fixture = new Fixture<>(item.getStackType());
        assertSame(item, fixture.view.extractItems(item, Actionable.SIMULATE, null));
        assertSame(item, fixture.view.injectItems(item, Actionable.SIMULATE, null));
        assertEquals(Arrays.asList("extractItems", "injectItems"), fixture.actions);
        assertSame(fixture.source, fixture.view.source());
    }

    private static <T extends IAEStack<T>> void assertLocalStorage(T item) {
        Fixture<T> fixture = new Fixture<>(item.getStackType());
        T ordinaryStorage = item.copy().setStackSize(5);
        fixture.handlers.add(fixture.handler(false, item));
        fixture.handlers.add(fixture.handler(false, ordinaryStorage));
        fixture.handlers.add(fixture.handler(true, item.copy().setStackSize(100)));
        fixture.handlers.add(null);

        IItemList<T> visible = fixture.view.getStorageList();
        assertEquals(item.getStackSize() + 5, visible.findPrecise(item).getStackSize());
        assertEquals(2, fixture.localReads);
        assertEquals(0, fixture.bridgeReads);
        assertNotSame(item, visible.findPrecise(item));
        visible.findPrecise(item).setStackSize(1);
        assertEquals(5, ordinaryStorage.getStackSize());
        assertEquals(item.getStackSize() + 5, fixture.view.getStorageList().findPrecise(item).getStackSize());
    }

    private static <T extends IAEStack<T>> void assertDisappearedIdentityIsNotified(T item) {
        Fixture<T> fixture = new Fixture<>(item.getStackType());
        fixture.handlers.add(fixture.handler(false, item));
        Receiver<T> receiver = new Receiver<>(null);
        fixture.view.addListener(receiver, null);
        assertEquals(item.getStackSize(), fixture.view.getStorageList().findPrecise(item).getStackSize());

        fixture.handlers.clear();
        fixture.subscriber.onListUpdate();
        assertEquals(1, receiver.changes.size());
        IItemList<T> changedIdentities = fixture.type.createPrimitiveList();
        for (T changed : receiver.changes.get(0)) changedIdentities.add(changed);
        assertNotNull(changedIdentities.findPrecise(item));
        // ContainerMEMonitorable reads the current count for each notified identity and sends zero when absent.
        assertNull(fixture.view.getStorageList().findPrecise(item));
        assertSame(fixture.view, receiver.lastMonitor);
    }

    private static IAEFluidStack fluid(int count) {
        Fluid fluid = new Fluid("subnet_monitor_" + UUID.randomUUID());
        FluidRegistry.registerFluid(fluid);
        return AEFluidStack.create(new FluidStack(fluid, count));
    }

    private static final class Receiver<T extends IAEStack<T>> implements IMEMonitorHandlerReceiver<T> {

        private final Object token;
        private final List<List<T>> changes = new ArrayList<>();
        private Object lastVerificationToken;
        private IBaseMonitor<T> lastMonitor;
        private boolean valid = true;

        private Receiver(Object token) {
            this.token = token;
        }

        @Override
        public boolean isValid(Object verificationToken) {
            lastVerificationToken = verificationToken;
            return valid && verificationToken == token;
        }

        @Override
        public void postChange(IBaseMonitor<T> monitor, Iterable<T> change, BaseActionSource source) {
            lastMonitor = monitor;
            List<T> copy = new ArrayList<>();
            for (T item : change) copy.add(item.copy());
            changes.add(copy);
        }

        @Override
        public void onListUpdate() {
            fail("A full source refresh must include disappeared identities in the change queue");
        }
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static final class Fixture<T extends IAEStack<T>> {

        private final IAEStackType<T> type;
        private final List<IMEInventoryHandler<T>> handlers = new ArrayList<>();
        private final List<String> actions = new ArrayList<>();
        private final IMEMonitor<T> source;
        private final TerminalSubnetMonitor<T> view;
        private IMEMonitorHandlerReceiver<T> subscriber;
        private Object sourceToken;
        private int subscriptions;
        private int unsubscriptions;
        private int localReads;
        private int bridgeReads;

        private Fixture(IAEStackType<T> type) {
            this.type = type;
            source = (IMEMonitor<T>) Proxy.newProxyInstance(
                IMEMonitor.class.getClassLoader(),
                new Class<?>[] { IMEMonitor.class },
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "addListener":
                            subscriptions++;
                            subscriber = (IMEMonitorHandlerReceiver<T>) args[0];
                            sourceToken = args[1];
                            return null;
                        case "removeListener":
                            assertSame(subscriber, args[0]);
                            unsubscriptions++;
                            subscriber = null;
                            return null;
                        case "extractItems":
                        case "injectItems":
                            actions.add(method.getName());
                            return args[0];
                        default:
                            throw new AssertionError("Unexpected native source call: " + method.getName());
                    }
                });
            view = new TerminalSubnetMonitor<>(source, type, () -> handlers);
        }

        private void fire(Iterable<T> items) {
            assertNotNull(subscriber);
            subscriber.postChange(source, items, null);
        }

        @SafeVarargs
        private final IMEInventoryHandler<T> handler(boolean networkBridge, T... items) {
            IMENetworkInventory<T> external = networkBridge ? (IMENetworkInventory<T>) Proxy.newProxyInstance(
                IMENetworkInventory.class.getClassLoader(),
                new Class<?>[] { IMENetworkInventory.class },
                (proxy, method, args) -> { throw new AssertionError("Bridge must not be traversed"); }) : null;
            return (IMEInventoryHandler<T>) Proxy.newProxyInstance(
                IMEInventoryHandler.class.getClassLoader(),
                new Class<?>[] { IMEInventoryHandler.class },
                (proxy, method, args) -> {
                    if (method.getName().equals("getExternalNetworkInventory")) return external;
                    if (method.getName().equals("getAvailableItems")) {
                        if (networkBridge) bridgeReads++;
                        else localReads++;
                        IItemList<T> out = (IItemList<T>) args[0];
                        for (T item : items) out.add(item.copy());
                        return out;
                    }
                    throw new AssertionError("Unexpected local handler call: " + method.getName());
                });
        }
    }
}
