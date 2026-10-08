package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.Test;

public class UpgradePreviewTest {

    @Test
    public void confirmationRequiresTheSameRadiusEvenWhenCurrentPositionsMatch() {
        ItemStack source = new ItemStack(new Item());
        ItemStack target = new ItemStack(new Item());
        BlockPos origin = new BlockPos(0, 64, 0);
        UpgradeMaterials materials = UpgradeMaterials.preview(Collections.singletonList(target), 1, true, () -> null);
        UpgradePreview radiusOne = new UpgradePreview(
            origin,
            true,
            1,
            UpgradeDirection.UPGRADE,
            null,
            source,
            materials,
            Collections.singletonList(origin),
            UpgradeFailure.READY);
        UpgradePreview same = new UpgradePreview(
            origin,
            true,
            1,
            UpgradeDirection.UPGRADE,
            null,
            source,
            materials,
            Collections.singletonList(origin),
            UpgradeFailure.READY);
        UpgradePreview radiusTwo = new UpgradePreview(
            origin,
            true,
            2,
            UpgradeDirection.UPGRADE,
            null,
            source,
            materials,
            Collections.singletonList(origin),
            UpgradeFailure.READY);
        assertTrue(radiusOne.sameSelection(same));
        assertFalse(radiusOne.sameSelection(radiusTwo));
    }
}
