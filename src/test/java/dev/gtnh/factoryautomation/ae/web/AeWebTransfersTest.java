package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.config.AccessRestriction;
import appeng.api.config.IncludeExclude;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;
import appeng.me.storage.MEInventoryHandler;
import appeng.util.item.AEItemStack;
import appeng.util.item.AEItemStackType;
import appeng.util.prioitylist.PrecisePriorityList;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class AeWebTransfersTest {

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @AfterClass
    public static void restore() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    @Test
    public void tracesOutgoingIncomingAndBothDirectionsWithoutPullingInSiblingBranches() {
        AeWebTransfers.Port ab = edge("a", "b"), bc = edge("b", "c"), db = edge("d", "b"), be = edge("b", "e"),
            de = edge("d", "e");
        List<AeWebTransfers.Port> all = Arrays.asList(ab, bc, db, be, de);
        assertEquals(Arrays.asList(bc, be), AeWebTransfers.reachable("b", all, "out"));
        assertEquals(Arrays.asList(ab, db), AeWebTransfers.reachable("b", all, "in"));
        assertEquals(Arrays.asList(bc, be, ab, db), AeWebTransfers.reachable("b", all, "both"));
    }

    @Test
    public void preservesParallelConnectionsSharedContainersAndCycles() {
        AeWebTransfers.Port ab = edge("a", "chest"), ab2 = edge("a", "chest"), bc = edge("chest", "b"),
            ca = edge("b", "a");
        List<AeWebTransfers.Port> all = Arrays.asList(ab, ab2, bc, ca);
        assertEquals(all, AeWebTransfers.reachable("a", all, "out"));
        assertEquals(
            4,
            AeWebTransfers.reachable("a", all, "both")
                .size());
        assertTrue(
            AeWebTransfers.reachable("disconnected", all, "out")
                .isEmpty());
    }

    @Test
    public void storageDirectionsRespectAccessAndNativeExtractionFilterWithoutQueryingInventory() {
        MEInventoryHandler<IAEItemStack> handler = handler();
        AEItemStack selected = AEItemStack.create(ToolBagTestItems.ordinary(1));
        AEItemStack other = AEItemStack.create(ToolBagTestItems.ordinary(1));
        IItemList<IAEItemStack> list = AEItemStackType.ITEM_STACK_TYPE.createPrimitiveList();
        list.add(selected);
        PrecisePriorityList<IAEItemStack> filter = new PrecisePriorityList<>(list);
        handler.setPartitionList(filter);
        handler.setExtractPartitionList(filter);
        handler.setIsExtractFilterActive(false);
        assertTrue(AeWebTransfers.storageAllows(handler, selected, false));
        assertFalse(AeWebTransfers.storageAllows(handler, other, false));
        assertTrue(AeWebTransfers.storageAllows(handler, other, true));
        handler.setIsExtractFilterActive(true);
        assertFalse(AeWebTransfers.storageAllows(handler, other, true));
        assertTrue(AeWebTransfers.storageAllows(handler, selected, true));
        handler.setWhitelist(IncludeExclude.BLACKLIST);
        assertFalse(AeWebTransfers.storageAllows(handler, selected, false));
        assertTrue(AeWebTransfers.storageAllows(handler, other, false));
        assertFalse(AeWebTransfers.storageAllows(handler, selected, true));
        handler.setBaseAccess(AccessRestriction.WRITE);
        assertFalse(AeWebTransfers.storageAllows(handler, other, true));
        assertTrue(AeWebTransfers.storageAllows(handler, other, false));
        handler.setBaseAccess(AccessRestriction.READ);
        assertFalse(AeWebTransfers.storageAllows(handler, other, false));
    }

    private static AeWebTransfers.Port edge(String from, String to) {
        return new AeWebTransfers.Port(null, null, false, from, to, "export", true, "");
    }

    @SuppressWarnings("unchecked")
    private static MEInventoryHandler<IAEItemStack> handler() {
        IMEInventoryHandler<IAEItemStack> nativeInventory = (IMEInventoryHandler<IAEItemStack>) Proxy.newProxyInstance(
            AeWebTransfersTest.class.getClassLoader(),
            new Class<?>[] { IMEInventoryHandler.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("getAccess")) return AccessRestriction.READ_WRITE;
                throw new AssertionError("Diagnostic may not simulate or mutate storage: " + method.getName());
            });
        return new MEInventoryHandler<>(nativeInventory, AEItemStackType.ITEM_STACK_TYPE);
    }
}
