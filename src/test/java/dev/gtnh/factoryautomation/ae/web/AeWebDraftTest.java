package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEStack;
import appeng.parts.reporting.PartPatternTerminal;
import appeng.tile.inventory.IAEStackInventory;
import appeng.tile.inventory.InvOperation;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class AeWebDraftTest {

    private static Object previousLoader;

    @BeforeClass
    public static void headlessModQueries() throws Exception {
        java.lang.reflect.Field instance = cpw.mods.fml.common.Loader.class.getDeclaredField("instance");
        instance.setAccessible(true);
        previousLoader = instance.get(null);
        java.lang.reflect.Field field = Class.forName("sun.misc.Unsafe")
            .getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Object unsafe = field.get(null);
        Object loader = unsafe.getClass()
            .getMethod("allocateInstance", Class.class)
            .invoke(unsafe, cpw.mods.fml.common.Loader.class);
        java.lang.reflect.Field mods = cpw.mods.fml.common.Loader.class.getDeclaredField("namedMods");
        mods.setAccessible(true);
        mods.set(loader, java.util.Collections.emptyMap());
        instance.set(null, loader);
    }

    @AfterClass
    public static void restoreModQueries() throws Exception {
        java.lang.reflect.Field instance = cpw.mods.fml.common.Loader.class.getDeclaredField("instance");
        instance.setAccessible(true);
        instance.set(null, previousLoader);
    }

    @Test
    public void nativeDraftInventoriesAcceptChangesWithoutPlacedHost() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
        for (boolean expanded : new boolean[] { false, true }) {
            PartPatternTerminal draft = AeWebDraftTerminal.create(expanded, ToolBagTestItems.ordinary(1));
            assertNull(draft.getHost());
            IAEStackInventory inputs = draft.getAEInventoryByName(StorageName.CRAFTING_INPUT);
            assertEquals(expanded ? 32 : 9, inputs.getSizeInventory());
            IAEStack<?> marker = (IAEStack<?>) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { IAEStack.class },
                (proxy, method, args) -> {
                    if (method.getName()
                        .equals("copy")) return proxy;
                    if (method.getName()
                        .equals("getStackSize")) return 1L;
                    return null;
                });
            inputs.putAEStackInSlot(inputs.getSizeInventory() - 1, marker);
            assertNotNull(inputs.getAEStackInSlot(inputs.getSizeInventory() - 1));
            if (expanded) {
                ((appeng.parts.reporting.PartPatternTerminalEx) draft).setInverted(true);
                assertNull(inputs.getAEStackInSlot(31));
                inputs.putAEStackInSlot(7, marker);
                assertNotNull(inputs.getAEStackInSlot(7));
            }
            draft.onChangeInventory(null, 1, InvOperation.values()[0], null, null);
            draft.saveAEStackInv();
        }
    }
}
