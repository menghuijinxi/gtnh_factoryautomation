package dev.gtnh.factoryautomation.item;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.Test;

public class HeldToolSessionTest {

    @Test
    public void vanillaPostRightClickCopyKeepsScreenUsable() {
        ItemStack original = new ItemStack(new Item());
        HeldToolSession screen = new HeldToolSession(original, 2);
        ItemStack liveHeld = ItemStack.copyItemStack(original);
        assertNotSame(original, liveHeld);
        assertTrue(screen.matches(liveHeld, 2));
    }

    @Test
    public void settingsChangesMustBeAppliedToTheLiveCopiedStack() {
        ItemStack original = new ItemStack(new Item());
        HeldToolSession screen = new HeldToolSession(original, 2);
        ItemStack liveHeld = ItemStack.copyItemStack(original);
        ToolSettings.read(liveHeld)
            .toggle(ToolSettings.CONFIRM)
            .write(liveHeld);
        assertFalse(screen.matches(liveHeld, 2));
        screen.acceptChange(liveHeld);
        assertTrue(screen.matches(ItemStack.copyItemStack(liveHeld), 2));
        assertFalse(
            ToolSettings.read(liveHeld)
                .confirm());
        assertTrue(
            ToolSettings.read(original)
                .confirm());
    }

    @Test
    public void changingSlotOrReplacingTheItemInvalidatesScreen() {
        ItemStack held = new ItemStack(new Item());
        HeldToolSession screen = new HeldToolSession(held, 2);
        assertFalse(screen.matches(ItemStack.copyItemStack(held), 3));
        assertFalse(screen.matches(new ItemStack(new Item()), 2));
        assertFalse(screen.matches(null, 2));
    }

    @Test
    public void externalNbtAndDamageChangesInvalidateScreen() {
        ItemStack held = new ItemStack(new Item());
        HeldToolSession screen = new HeldToolSession(held, 2);
        ItemStack modified = ItemStack.copyItemStack(held);
        ToolSettings.read(modified)
            .toggle(ToolSettings.DOWNGRADE)
            .write(modified);
        assertFalse(screen.matches(modified, 2));
        modified = ItemStack.copyItemStack(held);
        modified.setItemDamage(1);
        assertFalse(screen.matches(modified, 2));
    }

    @Test
    public void rememberedScopeCanChangeWithoutClosingConfirmation() {
        ItemStack held = new ItemStack(new Item());
        HeldToolSession screen = new HeldToolSession(held, 2);
        ToolSettings.read(held)
            .withConnected(false)
            .write(held);
        screen.acceptChange(held);
        ItemStack vanillaCopy = ItemStack.copyItemStack(held);
        assertTrue(screen.matches(vanillaCopy, 2));
        assertFalse(
            ToolSettings.read(vanillaCopy)
                .connected());
    }
}
