package dev.gtnh.factoryautomation.item;

import net.minecraft.item.ItemStack;

/** Vanilla copies the held stack after right-click. Bind a screen to its slot and contents, not object identity. */
public final class HeldToolSession {

    private final int selectedSlot;
    private ItemStack expected;

    public HeldToolSession(ItemStack held, int selectedSlot) {
        this.selectedSlot = selectedSlot;
        acceptChange(held);
    }

    public boolean matches(ItemStack held, int currentSlot) {
        return held != null && expected != null
            && currentSlot == selectedSlot
            && ItemStack.areItemStacksEqual(held, expected);
    }

    /** Called only after an authorized settings/scope change to the live inventory stack. */
    public void acceptChange(ItemStack held) {
        expected = ItemStack.copyItemStack(held);
    }
}
