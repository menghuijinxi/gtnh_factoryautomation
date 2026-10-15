package dev.gtnh.factoryautomation.assembly;

import static org.junit.Assert.*;

import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

import appeng.api.util.AECableType;

public class AssemblyWirelessTest {

    @Test
    public void everyAssemblyEndpointUsesWirelessAndHasNoNativeExtractionInventory() {
        AssemblyInputBus bus = new AssemblyInputBus("test_bus", 6, null, null);
        AssemblyInputHatch fluid = new AssemblyInputHatch("test_fluid", 6, null, null);
        AssemblyDispatchPort port = new AssemblyDispatchPort("test_port", 6, null, null);
        AssemblyPatternInput patterns = new AssemblyPatternInput("test_patterns", 10, null, null);
        for (ForgeDirection side : ForgeDirection.values()) {
            assertEquals(AECableType.NONE, bus.getCableConnectionType(side));
            assertEquals(AECableType.NONE, fluid.getCableConnectionType(side));
            assertEquals(AECableType.NONE, port.getCableConnectionType(side));
            assertEquals(AECableType.NONE, patterns.getCableConnectionType(side));
        }
        assertFalse(
            patterns.inventories()
                .hasNext());
        assertFalse(
            patterns.inventoriesReversed()
                .hasNext());
        assertFalse(
            patterns.getFirstNonEmptyInventory()
                .isPresent());
        assertNull(bus.getFirstValidStack(true));
        assertTrue(bus.needsPeriodicChecks());
        assertTrue(fluid.needsPeriodicChecks());
        assertNull(fluid.getFirstValidStack(true));
        assertEquals(0, fluid.getStoredFluids().length);
        assertTrue(patterns.supportsFluids());
        assertEquals(36, patterns.rows() * patterns.rowSize());
        assertTrue(patterns.newMetaEntity(null) instanceof AssemblyPatternInput);
        assertTrue(bus.newMetaEntity(null) instanceof AssemblyInputBus);
        assertTrue(fluid.newMetaEntity(null) instanceof AssemblyInputHatch);
        assertTrue(port.newMetaEntity(null) instanceof AssemblyDispatchPort);
    }
}
