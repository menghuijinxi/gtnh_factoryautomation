package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

import appeng.api.util.AECableType;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;

public class WirelessCraftingInputTest {

    @Test
    public void bothVariantsKeepNativePatternCapacityAndFluidSupport() {
        for (boolean fluids : new boolean[] { false, true }) {
            MTEHatchCraftingInputME original = new MTEHatchCraftingInputME(
                "native",
                fluids ? 10 : 6,
                null,
                null,
                fluids);
            WirelessCraftingInput wireless = variant(fluids);
            assertEquals(original.rows(), wireless.rows());
            assertEquals(original.rowSize(), wireless.rowSize());
            assertEquals(36, wireless.rows() * wireless.rowSize());
            assertEquals(original.getSizeInventory(), wireless.getSizeInventory());
            assertEquals(original.getCircuitSlot(), wireless.getCircuitSlot());
            assertEquals(fluids, wireless.supportsFluids());
            assertFalse(
                wireless.inventories()
                    .hasNext());
        }
    }

    @Test
    public void placedMachinesKeepTheirVariantAndHaveIndependentBindingsAndInventories() {
        for (boolean fluids : new boolean[] { false, true }) {
            WirelessCraftingInput prototype = variant(fluids);
            prototype.setCustomName("测试总成");
            WirelessCraftingInput placed = (WirelessCraftingInput) prototype.newMetaEntity(null);
            assertEquals(fluids, placed.supportsFluids());
            assertEquals(prototype.mName, placed.mName);
            assertNotSame(prototype.wirelessBinding(), placed.wirelessBinding());
            assertNotSame(prototype.getPatterns(), placed.getPatterns());
            assertFalse(placed.hasCustomName());
        }
    }

    @Test
    public void noFaceAdvertisesAPhysicalAeCable() {
        for (boolean fluids : new boolean[] { false, true }) {
            WirelessCraftingInput wireless = variant(fluids);
            for (ForgeDirection side : ForgeDirection.values()) {
                assertEquals(AECableType.NONE, wireless.getCableConnectionType(side));
            }
        }
    }

    private static WirelessCraftingInput variant(boolean fluids) {
        return new WirelessCraftingInput("wireless_test_" + fluids, fluids ? 10 : 6, null, null, fluids);
    }
}
