package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

import net.minecraft.item.ItemStack;

/** Payments follow replacement order, so a failed rollback retains its own glass variant. */
public final class MaterialEscrow {

    private final List<ItemStack> payments = new ArrayList<>();

    public void record(ItemStack stack) {
        payments.add(stack.copy());
    }

    public int count() {
        return payments.stream()
            .mapToInt(stack -> stack.stackSize)
            .sum();
    }

    public void refund(int count, IntPredicate retained, Consumer<ItemStack> give) {
        for (int i = 0; i < payments.size(); i++) {
            if (retained.test(i)) continue;
            ItemStack payment = payments.get(i);
            int returned = Math.min(count, payment.stackSize);
            if (returned <= 0) continue;
            ItemStack stack = payment.copy();
            stack.stackSize = returned;
            give.accept(stack);
            payment.stackSize -= returned;
            count -= returned;
        }
    }
}
