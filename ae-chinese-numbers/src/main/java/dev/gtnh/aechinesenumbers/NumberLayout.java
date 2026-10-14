package dev.gtnh.aechinesenumbers;

/** Fit the measured text and its shadow/outline into one 16-pixel item slot. */
public final class NumberLayout {

    private NumberLayout() {}

    public static float scale(int textWidth, boolean small, boolean outlined) {
        return Math.min(small ? 0.5f : 0.85f, 16f / (Math.max(0, textWidth) + (outlined ? 2 : 1)));
    }
}
