package dev.gtnh.factoryautomation.ae.pattern;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;

import appeng.api.storage.data.IAEStack;

/** Exact shared quantity rules for editing an installed pattern and preparing an automatic pattern. */
public final class PatternAmounts {

    private static final BigInteger MAX = BigInteger.valueOf(Long.MAX_VALUE);

    private PatternAmounts() {}

    public static IAEStack<?>[] scale(IAEStack<?>[] stacks, long numerator, long denominator) {
        if (numerator <= 0 || denominator <= 0) throw new PatternRecipe.Failure("invalid_pattern_amount");
        IAEStack<?>[] scaled = new IAEStack<?>[stacks.length];
        Map<IAEStack<?>, BigInteger> totals = new HashMap<>();
        for (int i = 0; i < stacks.length; i++) {
            IAEStack<?> stack = stacks[i];
            if (stack == null) continue;
            if (stack.getStackSize() <= 0) throw new PatternRecipe.Failure("invalid_pattern_amount");
            BigInteger[] amount = BigInteger.valueOf(stack.getStackSize())
                .multiply(BigInteger.valueOf(numerator))
                .divideAndRemainder(BigInteger.valueOf(denominator));
            if (amount[1].signum() != 0) throw new PatternRecipe.Failure("pattern_amount_fractional");
            if (amount[0].signum() <= 0 || amount[0].compareTo(MAX) > 0)
                throw new PatternRecipe.Failure("pattern_amount_overflow");
            if (totals.merge(stack, amount[0], BigInteger::add)
                .compareTo(MAX) > 0) throw new PatternRecipe.Failure("pattern_amount_overflow");
            scaled[i] = stack.copy()
                .setStackSize(amount[0].longValueExact());
        }
        return scaled;
    }
}
